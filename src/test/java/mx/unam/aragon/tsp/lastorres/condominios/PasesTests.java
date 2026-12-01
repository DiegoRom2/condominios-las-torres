package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.AccesosBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.PasesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.VisitantesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseNuevoDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.VisitanteDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.entities.PaseEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.NoEncontradoException;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.CodigosQr;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tokens;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IAccesoRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IPaseRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IResidenteRepository;

/**
 * Pases de entrada con QR: se generan, se usan una sola vez y solo el día elegido.
 * Usa los residentes de ejemplo de DatosIniciales (Laura y Carlos).
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:pases_test;DB_CLOSE_DELAY=-1",
                "ADMIN_PASSWORD=admin-test",
                "GUARDIA_PASSWORD=guardia-test"
        })
class PasesTests {

    private static final ZoneId ZONA_HORARIA = ZoneId.of("America/Mexico_City");

    @LocalServerPort
    private int port;

    /** Simulacro: las pruebas no mandan correos de verdad. */
    @MockitoBean
    private INotificacionService notificacionService;

    @Autowired
    private PasesBusinessLayer pasesBusinessLayer;

    @Autowired
    private VisitantesBusinessLayer visitantesBusinessLayer;

    @Autowired
    private AccesosBusinessLayer accesosBusinessLayer;

    @Autowired
    private IPaseRepository paseRepository;

    @Autowired
    private IAccesoRepository accesoRepository;

    @Autowired
    private IResidenteRepository residenteRepository;

    @Test
    void elPaseDeHoySirveUnaSolaVez() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Uno", carlos);
        PaseNuevoDto pase = pasesBusinessLayer.crear(visitante, carlos, null);

        assertTrue(pasesBusinessLayer.consultar(pase.codigo()).valido());
        pasesBusinessLayer.registrarEntrada(pase.codigo(), null);

        assertTrue(accesoRepository.existsByVisitante_IdAndFechaSalidaIsNull(visitante));
        assertEquals("USADO", pasesBusinessLayer.consultar(pase.codigo()).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(pase.codigo(), null));
    }

    @Test
    void enLaBaseSoloSeGuardaElHashDelCodigo() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("Dos", carlos), carlos, null);

        PaseEntity entity = paseRepository.findById(pase.id()).orElseThrow();
        assertEquals(Tokens.hash(pase.codigo()), entity.getCodigoHash());
        assertFalse(paseRepository.findAll().stream().anyMatch(p -> p.getCodigoHash().equals(pase.codigo())));
    }

    @Test
    void unResidenteNoPuedeHacerNiCancelarPasesDeVisitantesAjenos() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int laura = residente("laura.hernandez@ejemplo.com");
        int visitanteDeCarlos = nuevoVisitante("Tres", carlos);

        assertThrows(NoEncontradoException.class, () -> pasesBusinessLayer.crear(visitanteDeCarlos, laura, null));
        PaseNuevoDto pase = pasesBusinessLayer.crear(visitanteDeCarlos, carlos, null);
        assertThrows(NoEncontradoException.class, () -> pasesBusinessLayer.cancelar(pase.id(), laura));
        assertTrue(pasesBusinessLayer.consultar(pase.codigo()).valido());
    }

    @Test
    void siElVisitanteYaEstaDentroElPaseNoSeGasta() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Cuatro", carlos);
        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante, "Entró sin pase"));
        PaseNuevoDto pase = pasesBusinessLayer.crear(visitante, carlos, null);

        ReglaNegocioException e = assertThrows(ReglaNegocioException.class,
                () -> pasesBusinessLayer.registrarEntrada(pase.codigo(), null));

        assertTrue(e.getMessage().contains("ya está dentro"));
        assertTrue(pasesBusinessLayer.consultar(pase.codigo()).valido());
    }

    @Test
    void soloSePuedenHacerPasesDeHoyHasta30DiasDespues() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Cinco", carlos);
        LocalDate hoy = LocalDate.now(ZONA_HORARIA);

        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.crear(visitante, carlos, hoy.minusDays(1)));
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.crear(visitante, carlos, hoy.plusDays(31)));

        PaseNuevoDto futuro = pasesBusinessLayer.crear(visitante, carlos, hoy.plusDays(30));
        assertEquals("PROGRAMADO", pasesBusinessLayer.consultar(futuro.codigo()).estado());
        assertFalse(pasesBusinessLayer.consultar(futuro.codigo()).valido());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(futuro.codigo(), null));
    }

    @Test
    void unPaseDeAyerYaCaduco() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("Seis", carlos), carlos, null);
        PaseEntity entity = paseRepository.findById(pase.id()).orElseThrow();
        entity.setFecha(entity.getFecha().minusDays(1));
        paseRepository.save(entity);

        assertEquals("CADUCADO", pasesBusinessLayer.consultar(pase.codigo()).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(pase.codigo(), null));
    }

    @Test
    void unPaseCanceladoORechazadoYaNoSirve() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Siete", carlos);
        PaseNuevoDto cancelado = pasesBusinessLayer.crear(visitante, carlos, null);
        PaseNuevoDto rechazado = pasesBusinessLayer.crear(visitante, carlos, null);

        pasesBusinessLayer.cancelar(cancelado.id(), carlos);
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.rechazar(rechazado.codigo(), " "));
        pasesBusinessLayer.rechazar(rechazado.codigo(), "La identificación no coincide");

        assertEquals("CANCELADO", pasesBusinessLayer.consultar(cancelado.codigo()).estado());
        assertEquals("CANCELADO", pasesBusinessLayer.consultar(rechazado.codigo()).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(cancelado.codigo(), null));
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(rechazado.codigo(), null));
        assertTrue(pasesBusinessLayer.obtenerDeResidente(carlos).stream()
                .anyMatch(p -> p.descripcion().equals("Rechazado en la caseta: La identificación no coincide")));
    }

    @Test
    void siSeQuitaLaAutorizacionDelVisitanteSusPasesDejanDeServir() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Ocho", carlos);
        PaseNuevoDto pase = pasesBusinessLayer.crear(visitante, carlos, null);

        visitantesBusinessLayer.borrar(visitante);

        assertEquals("SIN_AUTORIZACION", pasesBusinessLayer.consultar(pase.codigo()).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(pase.codigo(), null));
    }

    @Test
    void unCodigoInventadoNoExiste() {
        assertEquals("NO_EXISTE", pasesBusinessLayer.consultar("inventado123").estado());
        assertEquals("NO_EXISTE", pasesBusinessLayer.consultar(null).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada("inventado123", null));
    }

    @Test
    void elQrTraeElEnlaceDeLaCaseta() throws Exception {
        String enlace = pasesBusinessLayer.enlaceCaseta(Tokens.generar());

        BufferedImage imagen = ImageIO.read(new ByteArrayInputStream(CodigosQr.png(enlace)));
        int[] pixeles = imagen.getRGB(0, 0, imagen.getWidth(), imagen.getHeight(), null, 0, imagen.getWidth());
        String leido = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(
                new RGBLuminanceSource(imagen.getWidth(), imagen.getHeight(), pixeles)))).getText();

        assertEquals(enlace, leido);
        assertTrue(leido.contains("/caseta/pase?c="));
    }

    @Test
    void laPantallaDelPaseEsSoloParaLaCaseta() throws Exception {
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        URI url = URI.create("http://localhost:" + port + "/caseta/pase?c=inventado123");

        HttpResponse<String> sinSesion = http.send(HttpRequest.newBuilder(url).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(302, sinSesion.statusCode());
        assertTrue(sinSesion.headers().firstValue("Location").orElse("").endsWith("/login"));

        String basic = Base64.getEncoder().encodeToString("guardia:guardia-test".getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> guardia = http.send(HttpRequest.newBuilder(url).header("Authorization", "Basic " + basic)
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, guardia.statusCode());
        assertTrue(guardia.body().contains("Este pase no existe"));
    }

    private int residente(String correo) {
        return residenteRepository.findAll().stream()
                .filter(r -> r.getCorreo().equals(correo))
                .map(ResidenteEntity::getId)
                .findFirst()
                .orElseThrow();
    }

    private int nuevoVisitante(String nombre, int residenteId) {
        return visitantesBusinessLayer.agregar(new VisitanteDtoIn(nombre, "Prueba Pase", "", residenteId)).getId();
    }
}
