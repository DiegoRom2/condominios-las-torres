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
import java.util.List;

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
        assertTrue(html.contains("Caseta</a>"));
        assertFalse(html.contains("(Inicio)"), "el menú dice solo \"Caseta\"");
        assertTrue(html.contains("Ver bitácora"));
        assertFalse(html.contains("href=\"/visitantes\""), "el guardia no ve Visitantes en el menú");
        assertFalse(html.contains("Solicitudes de cuenta"));
    }

    @Test
    void elMenuDelAdminAgrupaResidentesYTorres() throws Exception {
        String html = get("/visitantes", "admin:admin-test").body();
        assertTrue(html.contains("class=\"desplegable\""));
        assertTrue(html.contains("Residentes</span>"));
        assertTrue(html.contains("Torres</span></a>"));
        // Solicitudes de cuenta ya no va en el menú: es un botón en Residentes, y de ahí se regresa con "Volver a Residentes"
        assertFalse(html.contains("Solicitudes de cuenta"));
        assertTrue(get("/solicitudes", "admin:admin-test").body().contains("Volver a Residentes"));
        assertFalse(html.contains("href=\"/bitacora\">Bitácora"), "la bitácora ya no va en el menú");

        String torres = get("/viviendas", "admin:admin-test").body();
        assertTrue(torres.contains("<h1>Torres</h1>"));
    }

    @Test
    void losFormulariosMarcanConAsteriscoLosCamposObligatorios() throws Exception {
        String registro = get("/registro", null).body(); // página pública, sin sesión
        assertTrue(registro.contains("Campo obligatorio"));
        // 9 campos obligatorios más el de la nota
        assertEquals(10, registro.split("class=\"obligatorio\"", -1).length - 1);
        // El apellido materno sigue diciendo "(opcional)" y no lleva asterisco
        assertTrue(registro.contains("Apellido materno <span class=\"suave\">(opcional)</span></label>"));
        assertTrue(registro.contains("Mínimo 8 caracteres. Máximo 12."));
        for (String ruta : List.of("/residentes/nuevo", "/visitantes/nuevo", "/viviendas/nueva")) {
            String html = get(ruta, "admin:admin-test").body();
            assertTrue(html.contains("Campo obligatorio") && html.contains("class=\"obligatorio\""), ruta);
        }
    }

    @Test
    void elTelefonoSeMuestraConLada() {
        assertEquals("+52 55 1122 3344", Telefonos.conLada("5511223344"));
        assertEquals("123", Telefonos.conLada("123"));
        assertEquals(null, Telefonos.conLada(null));
    }

    /** usuario = "nombre:contraseña", o null para entrar sin sesión. */
    private HttpResponse<String> get(String ruta, String usuario) throws Exception {
        HttpRequest.Builder peticion = HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta)).GET();
        if (usuario != null) {
            peticion.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(usuario.getBytes(StandardCharsets.UTF_8)));
        }
        return HttpClient.newHttpClient().send(peticion.build(), HttpResponse.BodyHandlers.ofString());
    }
}
