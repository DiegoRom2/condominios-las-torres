package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.util.Map;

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
import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseNuevoDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.VisitanteDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.entities.PaseEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.NoEncontradoException;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.CodigosTemporales;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tokens;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IAccesoRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IPaseRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IResidenteRepository;

/**
 * Pases de entrada con QR dinámico: se generan, se abren en un solo celular, el QR cambia cada
 * 30 segundos, y se usan una sola vez y solo el día elegido.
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
    private CodigosTemporales codigosTemporales;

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
        String t = codigosTemporales.codigoActual(pase.id());

        assertTrue(pasesBusinessLayer.consultar(pase.id(), t).valido());
        pasesBusinessLayer.registrarEntrada(pase.id(), t, null);

        assertTrue(accesoRepository.existsByVisitante_IdAndFechaSalidaIsNull(visitante));
        assertEquals("USADO", pasesBusinessLayer.consultar(pase.id(), t).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(pase.id(), t, null));
    }

    @Test
    void enLaBaseSoloSeGuardaElHashDelEnlace() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("Dos", carlos), carlos, null);

        PaseEntity entity = paseRepository.findById(pase.id()).orElseThrow();
        assertEquals(Tokens.hash(pase.codigo()), entity.getCodigoHash());
        assertFalse(paseRepository.findAll().stream().anyMatch(p -> p.getCodigoHash().equals(pase.codigo())));
    }

    @Test
    void unResidenteNoPuedeHacerNiCambiarPasesDeVisitantesAjenos() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int laura = residente("laura.hernandez@ejemplo.com");
        int visitanteDeCarlos = nuevoVisitante("Tres", carlos);

        assertThrows(NoEncontradoException.class, () -> pasesBusinessLayer.crear(visitanteDeCarlos, laura, null));
        PaseNuevoDto pase = pasesBusinessLayer.crear(visitanteDeCarlos, carlos, null);
        assertThrows(NoEncontradoException.class, () -> pasesBusinessLayer.cancelar(pase.id(), laura));
        assertThrows(NoEncontradoException.class, () -> pasesBusinessLayer.liberarCelular(pase.id(), laura));
        assertTrue(pasesBusinessLayer.consultar(pase.id(), codigosTemporales.codigoActual(pase.id())).valido());
    }

    @Test
    void elEnlaceSeQuedaEnElPrimerCelularQueLoAbre() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("Cuatro", carlos), carlos, null);

        // Antes de abrirlo no hay QR (WhatsApp y otras apps abren los enlaces solas para la vista previa)
        assertEquals("SIN_ABRIR", pasesBusinessLayer.paraVisitante(pase.codigo(), null).estado());
        assertNull(pasesBusinessLayer.paraVisitante(pase.codigo(), null).qr());

        pasesBusinessLayer.abrir(pase.codigo(), "celular-de-la-visita");
        assertEquals("VIGENTE", pasesBusinessLayer.paraVisitante(pase.codigo(), "celular-de-la-visita").estado());
        assertNotNull(pasesBusinessLayer.paraVisitante(pase.codigo(), "celular-de-la-visita").qr());

        // Reenviado a otro celular: no se abre
        assertEquals("OTRO_CELULAR", pasesBusinessLayer.paraVisitante(pase.codigo(), "otro-celular").estado());
        assertNull(pasesBusinessLayer.paraVisitante(pase.codigo(), "otro-celular").qr());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.abrir(pase.codigo(), "otro-celular"));

        // El residente lo libera: ahora sí se puede abrir en otro
        pasesBusinessLayer.liberarCelular(pase.id(), carlos);
        pasesBusinessLayer.abrir(pase.codigo(), "otro-celular");
        assertEquals("OTRO_CELULAR", pasesBusinessLayer.paraVisitante(pase.codigo(), "celular-de-la-visita").estado());
    }

    @Test
    void elQrDeLaVisitaTraeElPaseYElCodigoDelMomento() throws Exception {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("Cinco", carlos), carlos, null);
        pasesBusinessLayer.abrir(pase.codigo(), "celular");

        String leido = leerQr(pasesBusinessLayer.paraVisitante(pase.codigo(), "celular").qr());

        assertTrue(leido.contains("/caseta/pase?p=" + pase.id() + "&t="), leido);
        String t = leido.substring(leido.indexOf("&t=") + 3);
        assertTrue(pasesBusinessLayer.consultar(pase.id(), t).valido());
    }

    @Test
    void unaCapturaViejaDelQrNoSirve() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("Seis", carlos), carlos, null);
        long ahora = codigosTemporales.intervaloActual();

        // Al escanear: se acepta el QR actual y el anterior; uno de hace 3 intervalos ya no
        assertTrue(pasesBusinessLayer.consultar(pase.id(), codigosTemporales.codigo(pase.id(), ahora - 1)).valido());
        assertEquals("QR_VENCIDO",
                pasesBusinessLayer.consultar(pase.id(), codigosTemporales.codigo(pase.id(), ahora - 3)).estado());
        // Un código de otro pase tampoco sirve
        assertEquals("QR_VENCIDO", pasesBusinessLayer.consultar(pase.id(), codigosTemporales.codigoActual(pase.id() + 1000)).estado());
        // Al registrar, el guardia tiene unos minutos para revisar la identificación, pero no más
        assertThrows(ReglaNegocioException.class,
                () -> pasesBusinessLayer.registrarEntrada(pase.id(), codigosTemporales.codigo(pase.id(), ahora - 25), null));
        pasesBusinessLayer.registrarEntrada(pase.id(), codigosTemporales.codigo(pase.id(), ahora - 3), null);
        assertEquals("USADO", pasesBusinessLayer.consultar(pase.id(), codigosTemporales.codigoActual(pase.id())).estado());
    }

    @Test
    void siElVisitanteYaEstaDentroElPaseNoSeGasta() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Siete", carlos);
        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante, "Entró sin pase"));
        PaseNuevoDto pase = pasesBusinessLayer.crear(visitante, carlos, null);
        String t = codigosTemporales.codigoActual(pase.id());

        ReglaNegocioException e = assertThrows(ReglaNegocioException.class,
                () -> pasesBusinessLayer.registrarEntrada(pase.id(), t, null));

        assertTrue(e.getMessage().contains("ya está dentro"));
        assertTrue(pasesBusinessLayer.consultar(pase.id(), t).valido());
    }

    @Test
    void soloSePuedenHacerPasesDeHoyHasta30DiasDespues() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Ocho", carlos);
        LocalDate hoy = LocalDate.now(ZONA_HORARIA);

        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.crear(visitante, carlos, hoy.minusDays(1)));
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.crear(visitante, carlos, hoy.plusDays(31)));

        PaseNuevoDto futuro = pasesBusinessLayer.crear(visitante, carlos, hoy.plusDays(30));
        String t = codigosTemporales.codigoActual(futuro.id());
        assertEquals("PROGRAMADO", pasesBusinessLayer.consultar(futuro.id(), t).estado());
        assertFalse(pasesBusinessLayer.consultar(futuro.id(), t).valido());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(futuro.id(), t, null));
        // La visita lo puede abrir, pero el QR aparece hasta ese día
        pasesBusinessLayer.abrir(futuro.codigo(), "celular");
        assertNull(pasesBusinessLayer.paraVisitante(futuro.codigo(), "celular").qr());
    }

    @Test
    void unPaseDeAyerYaCaduco() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("Nueve", carlos), carlos, null);
        PaseEntity entity = paseRepository.findById(pase.id()).orElseThrow();
        entity.setFecha(entity.getFecha().minusDays(1));
        paseRepository.save(entity);
        String t = codigosTemporales.codigoActual(pase.id());

        assertEquals("CADUCADO", pasesBusinessLayer.consultar(pase.id(), t).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(pase.id(), t, null));
    }

    @Test
    void unPaseCanceladoORechazadoYaNoSirve() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Diez", carlos);
        PaseNuevoDto cancelado = pasesBusinessLayer.crear(visitante, carlos, null);
        String tc = codigosTemporales.codigoActual(cancelado.id());
        pasesBusinessLayer.cancelar(cancelado.id(), carlos);
        // Ya cancelado, se puede generar otro para el mismo día
        PaseNuevoDto rechazado = pasesBusinessLayer.crear(visitante, carlos, null);
        String tr = codigosTemporales.codigoActual(rechazado.id());

        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.rechazar(rechazado.id(), tr, " ", "GUARDIA"));
        pasesBusinessLayer.rechazar(rechazado.id(), tr, "La identificación no coincide", "GUARDIA");

        assertEquals("CANCELADO", pasesBusinessLayer.consultar(cancelado.id(), tc).estado());
        assertEquals("CANCELADO", pasesBusinessLayer.consultar(rechazado.id(), tr).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(cancelado.id(), tc, null));
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(rechazado.id(), tr, null));
        // En "Mis pases QR": estado, motivo y quién lo rechazó o canceló
        PaseDto paseRechazado = pasesBusinessLayer.obtenerPropio(rechazado.id(), carlos);
        assertEquals("Rechazado", paseRechazado.estado());
        assertEquals("La identificación no coincide", paseRechazado.motivo());
        assertEquals("Guardia", paseRechazado.canceladoPor());
        PaseDto paseCancelado = pasesBusinessLayer.obtenerPropio(cancelado.id(), carlos);
        assertEquals("Cancelado", paseCancelado.estado());
        assertEquals("Lo cancelaste tú", paseCancelado.motivo());
        assertEquals("Tú", paseCancelado.canceladoPor());
        assertEquals("RESIDENTE", paseRepository.findById(cancelado.id()).orElseThrow().getCanceladoPor());
        assertEquals("GUARDIA", paseRepository.findById(rechazado.id()).orElseThrow().getCanceladoPor());
    }

    @Test
    void siLoRechazaElAdministradorElResidenteLoVe() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("DiezB", carlos), carlos, null);
        pasesBusinessLayer.rechazar(pase.id(), codigosTemporales.codigoActual(pase.id()), "No trae identificación", "ADMIN");

        PaseDto dto = pasesBusinessLayer.obtenerPropio(pase.id(), carlos);
        assertEquals("Admin", dto.canceladoPor());
        assertEquals("No trae identificación", dto.motivo());
        // Con el filtro de la tabla por estado y por motivo
        assertTrue(pasesBusinessLayer.buscarDeResidente(carlos, Consulta.de(Map.of("estado", "Rechazado"))).filas().stream()
                .anyMatch(p -> p.id() == pase.id()));
        assertTrue(pasesBusinessLayer.buscarDeResidente(carlos, Consulta.de(Map.of("estado", "Vigente"))).filas().stream()
                .noneMatch(p -> p.id() == pase.id()));
        assertTrue(pasesBusinessLayer.buscarDeResidente(carlos, Consulta.de(Map.of("motivo", "identificación"))).filas().stream()
                .anyMatch(p -> p.id() == pase.id()));
    }

    @Test
    void elFiltroPorDiaDeLosPasesAceptaDiasQueNoLlegan() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        LocalDate manana = LocalDate.now(ZoneId.of("America/Mexico_City")).plusDays(1);
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("DiezC", carlos), carlos, manana);

        var resultado = pasesBusinessLayer.buscarDeResidente(carlos, Consulta.de(Map.of("dia", manana.toString())));
        assertTrue(resultado.invalidos().isEmpty());
        assertTrue(resultado.filas().stream().anyMatch(p -> p.id() == pase.id() && p.estado().equals("Programado")));
    }

    @Test
    void soloHayUnPaseSinUsarPorVisitanteYDia() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("DiezE", carlos);
        LocalDate manana = LocalDate.now(ZoneId.of("America/Mexico_City")).plusDays(1);
        PaseNuevoDto hoy = pasesBusinessLayer.crear(visitante, carlos, null);

        // Otro para hoy no: primero se usa (o se cancela) el que ya tiene
        ReglaNegocioException error = assertThrows(ReglaNegocioException.class,
                () -> pasesBusinessLayer.crear(visitante, carlos, null));
        assertTrue(error.getMessage().contains("ya tiene un pase QR para el"), error.getMessage());
        // Para otro día sí, pero solo uno
        pasesBusinessLayer.crear(visitante, carlos, manana);
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.crear(visitante, carlos, manana));

        // Ya usado el de hoy (entra y sale), se puede generar otro para hoy (viene otra vez en la tarde)
        pasesBusinessLayer.registrarEntrada(hoy.id(), codigosTemporales.codigoActual(hoy.id()), "Visita");
        salir(visitante);
        pasesBusinessLayer.crear(visitante, carlos, null);
    }

    @Test
    void siLaCasetaLoDejaEntrarSinEscanearElPaseQuedaUsado() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("DiezF", carlos);
        PaseNuevoDto pase = pasesBusinessLayer.crear(visitante, carlos, null);
        LocalDate manana = LocalDate.now(ZoneId.of("America/Mexico_City")).plusDays(1);
        PaseNuevoDto paseManana = pasesBusinessLayer.crear(visitante, carlos, manana);
        assertTrue(pasesBusinessLayer.visitantesConPaseHoy().contains(visitante), "la caseta avisa que trae pase");

        // Entrada a mano, sin escanear el QR
        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante, "Visita familiar"));

        assertEquals("USADO", pasesBusinessLayer.consultar(pase.id(), codigosTemporales.codigoActual(pase.id())).estado());
        assertEquals("Usado", pasesBusinessLayer.obtenerPropio(pase.id(), carlos).estado());
        assertFalse(pasesBusinessLayer.visitantesConPaseHoy().contains(visitante));
        // El de mañana no se toca
        assertEquals("Programado", pasesBusinessLayer.obtenerPropio(paseManana.id(), carlos).estado());
        // Al salir, ese pase ya no sirve para volver a entrar
        salir(visitante);
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(
                pase.id(), codigosTemporales.codigoActual(pase.id()), null));
    }

    /** Autoriza la salida del visitante (debe estar dentro). */
    private void salir(int visitanteId) {
        AccesoDto dentro = accesosBusinessLayer.obtenerDentro().stream()
                .filter(a -> a.getVisitanteId() == visitanteId).findFirst().orElseThrow();
        accesosBusinessLayer.registrarSalida(dentro.getId());
    }

    @Test
    void elResidenteNoPuedeVerPasesDeOtro() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        PaseNuevoDto pase = pasesBusinessLayer.crear(nuevoVisitante("DiezD", carlos), carlos, null);
        int laura = residente("laura.hernandez@ejemplo.com");
        assertThrows(NoEncontradoException.class, () -> pasesBusinessLayer.obtenerPropio(pase.id(), laura));
    }

    @Test
    void siSeQuitaLaAutorizacionDelVisitanteSusPasesDejanDeServir() {
        int carlos = residente("carlos.mendoza@ejemplo.com");
        int visitante = nuevoVisitante("Once", carlos);
        PaseNuevoDto pase = pasesBusinessLayer.crear(visitante, carlos, null);
        String t = codigosTemporales.codigoActual(pase.id());

        visitantesBusinessLayer.borrar(visitante);

        assertEquals("SIN_AUTORIZACION", pasesBusinessLayer.consultar(pase.id(), t).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(pase.id(), t, null));
    }

    @Test
    void unPaseOEnlaceInventadoNoExiste() {
        assertEquals("NO_EXISTE", pasesBusinessLayer.consultar(999999, "abcdefghijkl").estado());
        assertEquals("NO_EXISTE", pasesBusinessLayer.consultar(null, null).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.registrarEntrada(999999, "abcdefghijkl", null));
        assertEquals("NO_EXISTE", pasesBusinessLayer.paraVisitante("inventado123", null).estado());
        assertThrows(ReglaNegocioException.class, () -> pasesBusinessLayer.abrir("inventado123", "celular"));
    }

    @Test
    void laPantallaDelGuardiaPideSesionYLaDeLaVisitaNo() throws Exception {
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        URI caseta = URI.create("http://localhost:" + port + "/caseta/pase?p=999999&t=abcdefghijkl");

        HttpResponse<String> sinSesion = http.send(HttpRequest.newBuilder(caseta).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(302, sinSesion.statusCode());
        assertTrue(sinSesion.headers().firstValue("Location").orElse("").endsWith("/login"));

        String basic = Base64.getEncoder().encodeToString("guardia:guardia-test".getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> guardia = http.send(HttpRequest.newBuilder(caseta).header("Authorization", "Basic " + basic)
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, guardia.statusCode());
        assertTrue(guardia.body().contains("Este pase no existe"));

        URI visita = URI.create("http://localhost:" + port + "/pase/inventado123");
        HttpResponse<String> publica = http.send(HttpRequest.newBuilder(visita).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, publica.statusCode());
        assertTrue(publica.body().contains("Este enlace no es válido"));
    }

    private int residente(String correo) {
        return residenteRepository.findAll().stream()
                .filter(r -> r.getCorreo().equals(correo))
                .map(ResidenteEntity::getId)
                .findFirst()
                .orElseThrow();
    }

    /** Lee el texto de un QR que viene como data URL (data:image/png;base64,...). */
    private static String leerQr(String dataUrl) throws Exception {
        byte[] png = Base64.getDecoder().decode(dataUrl.substring(dataUrl.indexOf(',') + 1));
        BufferedImage imagen = ImageIO.read(new ByteArrayInputStream(png));
        int[] pixeles = imagen.getRGB(0, 0, imagen.getWidth(), imagen.getHeight(), null, 0, imagen.getWidth());
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(
                new RGBLuminanceSource(imagen.getWidth(), imagen.getHeight(), pixeles)))).getText();
    }

    private int nuevoVisitante(String nombre, int residenteId) {
        return visitantesBusinessLayer.agregar(new VisitanteDtoIn(nombre, "Prueba", "Pase", "", residenteId)).getId();
    }
}
