package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Telefonos;

/**
 * Menú por rol, la caseta como página de inicio (con los contadores) y el teléfono con lada.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:menu_test;DB_CLOSE_DELAY=-1",
                "ADMIN_PASSWORD=admin-test",
                "GUARDIA_PASSWORD=guardia-test"
        })
class MenuYTextosTests {

    @LocalServerPort
    private int port;

    @MockitoBean
    private INotificacionService notificacionService;

    @Test
    void elInicioDelAdminYDelGuardiaEsLaCaseta() throws Exception {
        for (String usuario : new String[] { "admin:admin-test", "guardia:guardia-test" }) {
            HttpResponse<String> respuesta = get("/", usuario);
            assertEquals(302, respuesta.statusCode(), usuario);
            assertTrue(respuesta.headers().firstValue("Location").orElse("").endsWith("/caseta"), usuario);
        }
    }

    @Test
    void laCasetaMuestraLosContadoresAlGuardiaYSuMenuSoloTieneLaCaseta() throws Exception {
        String html = get("/caseta", "guardia:guardia-test").body();
        assertTrue(html.contains("Visitantes dentro"));
        assertTrue(html.contains("Visitantes registrados"));
        assertTrue(html.contains("Autorizar entrada"));
        // En la salida el guardia también decide (revisa antes de levantar la plumilla)
        assertTrue(html.contains("Autorizar salida") || html.contains("No hay visitantes dentro"));
        assertTrue(html.contains("Caseta (Inicio)"));
        assertTrue(html.contains("Ver bitácora"));
        assertFalse(html.contains("href=\"/visitantes\""), "el guardia no ve Visitantes en el menú");
        assertFalse(html.contains("Solicitudes de cuenta"));
    }

    @Test
    void elMenuDelAdminAgrupaResidentesTorresYSolicitudesDeCuenta() throws Exception {
        String html = get("/visitantes", "admin:admin-test").body();
        assertTrue(html.contains("class=\"desplegable\""));
        assertTrue(html.contains("Torres</span></a>"));
        assertTrue(html.contains("Solicitudes de cuenta"));
        assertFalse(html.contains("href=\"/bitacora\">Bitácora"), "la bitácora ya no va en el menú");

        String torres = get("/viviendas", "admin:admin-test").body();
        assertTrue(torres.contains("<h1>Torres</h1>"));
    }

    @Test
    void elTelefonoSeMuestraConLada() {
        assertEquals("+52 55 1122 3344", Telefonos.conLada("5511223344"));
        assertEquals("123", Telefonos.conLada("123"));
        assertEquals(null, Telefonos.conLada(null));
    }

    private HttpResponse<String> get(String ruta, String usuario) throws Exception {
        String basic = Base64.getEncoder().encodeToString(usuario.getBytes(StandardCharsets.UTF_8));
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta))
                .header("Authorization", "Basic " + basic)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
    }
}
