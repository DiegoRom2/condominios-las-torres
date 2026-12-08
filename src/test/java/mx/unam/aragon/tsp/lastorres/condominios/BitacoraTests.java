package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.AccesosBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.VisitantesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.VisitanteDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IAccesoRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IResidenteRepository;

/**
 * Bitácora: la vivienda se guarda en partes (torre, número, piso) y la última salida de un visitante se
 * puede anular si se registró por error.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:bitacora_test;DB_CLOSE_DELAY=-1",
                "ADMIN_PASSWORD=admin-test",
                "GUARDIA_PASSWORD=guardia-test"
        })
class BitacoraTests {

    @LocalServerPort
    private int port;

    /** Simulacro: las pruebas no mandan correos de verdad. */
    @MockitoBean
    private INotificacionService notificacionService;

    @Autowired
    private AccesosBusinessLayer accesosBusinessLayer;

    @Autowired
    private VisitantesBusinessLayer visitantesBusinessLayer;

    @Autowired
    private IAccesoRepository accesoRepository;

    @Autowired
    private IResidenteRepository residenteRepository;

    @Test
    void laBitacoraGuardaTorreNumeroYPisoPorSeparado() {
        ResidenteEntity laura = residente("laura.hernandez@ejemplo.com");
        int visitante = nuevoVisitante("Torre");

        int acceso = entrar(visitante);

        AccesoDto dto = accesosBusinessLayer.obtenerPorId(acceso);
        assertEquals(laura.getVivienda().getTorre(), dto.getTorre());
        assertEquals(laura.getVivienda().getNumero(), dto.getNumero());
        assertEquals(laura.getVivienda().getPiso(), dto.getPiso());
        assertEquals("Torre " + dto.getTorre() + " - " + dto.getNumero(), dto.getVivienda());
    }

    @Test
    void laUltimaSalidaSePuedeAnularYElVisitanteVuelveADentro() {
        int visitante = nuevoVisitante("Uno");
        int acceso = entrar(visitante);
        accesosBusinessLayer.registrarSalida(acceso);
        assertFalse(accesoRepository.existsByVisitante_IdAndFechaSalidaIsNull(visitante));
        assertTrue(anulable(acceso));

        accesosBusinessLayer.anularSalida(acceso);

        assertTrue(accesoRepository.existsByVisitante_IdAndFechaSalidaIsNull(visitante));
        assertFalse(anulable(acceso));
    }

    @Test
    void soloSeAnulaLaUltimaSalidaDelVisitante() {
        int visitante = nuevoVisitante("Dos");
        int primero = entrar(visitante);
        accesosBusinessLayer.registrarSalida(primero);
        int segundo = entrar(visitante);
        accesosBusinessLayer.registrarSalida(segundo);

        assertFalse(anulable(primero));
        assertTrue(anulable(segundo));
        assertThrows(ReglaNegocioException.class, () -> accesosBusinessLayer.anularSalida(primero));
    }

    @Test
    void siYaVolvioAEntrarNoSePuedeAnularLaSalidaAnterior() {
        int visitante = nuevoVisitante("Tres");
        int primero = entrar(visitante);
        accesosBusinessLayer.registrarSalida(primero);
        entrar(visitante);

        ReglaNegocioException e = assertThrows(ReglaNegocioException.class,
                () -> accesosBusinessLayer.anularSalida(primero));
        assertTrue(e.getMessage().contains("ya volvió a entrar"), e.getMessage());
    }

    @Test
    void noSeAnulaUnAccesoSinSalidaNiElDeUnVisitanteQueYaNoEstaAutorizado() {
        int dentro = nuevoVisitante("Cuatro");
        int acceso = entrar(dentro);
        assertThrows(ReglaNegocioException.class, () -> accesosBusinessLayer.anularSalida(acceso));

        int borrado = nuevoVisitante("Cinco");
        int otro = entrar(borrado);
        accesosBusinessLayer.registrarSalida(otro);
        visitantesBusinessLayer.borrar(borrado);
        assertFalse(anulable(otro));
        assertThrows(ReglaNegocioException.class, () -> accesosBusinessLayer.anularSalida(otro));
    }

    @Test
    void elGuardiaPuedeAnularDesdeLaApi() throws Exception {
        int visitante = nuevoVisitante("Seis");
        int acceso = entrar(visitante);
        accesosBusinessLayer.registrarSalida(acceso);

        String basic = Base64.getEncoder().encodeToString("guardia:guardia-test".getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> respuesta = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/accesos/" + acceso + "/anular-salida"))
                .header("Authorization", "Basic " + basic)
                .PUT(HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());

        assertEquals(200, respuesta.statusCode(), respuesta.body());
        assertTrue(accesoRepository.existsByVisitante_IdAndFechaSalidaIsNull(visitante));
    }

    private boolean anulable(int acceso) {
        return accesosBusinessLayer.obtenerTodos().stream()
                .filter(a -> a.getId() == acceso)
                .findFirst()
                .orElseThrow()
                .isAnulable();
    }

    private int entrar(int visitante) {
        return accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante, "Prueba de bitácora")).getId();
    }

    private int nuevoVisitante(String nombre) {
        ResidenteEntity laura = residente("laura.hernandez@ejemplo.com");
        return visitantesBusinessLayer.agregar(new VisitanteDtoIn(nombre, "Bitácora", "", "", laura.getId())).getId();
    }

    private ResidenteEntity residente(String correo) {
        return residenteRepository.findAll().stream()
                .filter(r -> r.getCorreo().equals(correo))
                .findFirst()
                .orElseThrow();
    }
}
