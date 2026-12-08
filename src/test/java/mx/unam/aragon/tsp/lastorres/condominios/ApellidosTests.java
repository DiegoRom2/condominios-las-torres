package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Nombres;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IViviendaRepository;

/**
 * Nombre, apellido paterno y apellido materno van separados; el materno es opcional.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:apellidos_test;DB_CLOSE_DELAY=-1",
                "ADMIN_PASSWORD=admin-test",
                "GUARDIA_PASSWORD=guardia-test"
        })
class ApellidosTests {

    @LocalServerPort
    private int port;

    /** Simulacro: las pruebas no mandan correos de verdad. */
    @MockitoBean
    private INotificacionService notificacionService;

    @Autowired
    private IViviendaRepository viviendaRepository;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void elNombreCompletoJuntaLasPartesYElMaternoEsOpcional() {
        assertEquals("Laura Hernández Ruiz", Nombres.completo("Laura", "Hernández", "Ruiz"));
        assertEquals("Mario Soto", Nombres.completo("Mario", "Soto", ""));
        assertEquals("Mario Soto", Nombres.completo(" Mario ", " Soto ", null));
    }

    @Test
    void laApiAceptaUnResidenteSinApellidoMaterno() throws Exception {
        int vivienda = viviendaRepository.findAll().get(0).getId();
        HttpResponse<String> creado = post("/api/v1/residentes", """
                { "nombre": "Mario", "apellidoPaterno": "Soto", "correo": "mario.soto@ejemplo.com",
                  "telefono": "5512345678", "viviendaId": %d }""".formatted(vivienda));
        assertEquals(201, creado.statusCode(), creado.body());

        String id = creado.body().replaceAll(".*\"id\"\\s*:\\s*(\\d+).*", "$1");
        String residente = get("/api/v1/residentes/" + id).body();
        assertTrue(residente.contains("\"apellidoPaterno\":\"Soto\""), residente);
        assertTrue(residente.contains("\"apellidoMaterno\":\"\""), residente);
        assertTrue(residente.contains("\"nombreCompleto\":\"Mario Soto\""), residente);
    }

    @Test
    void elApellidoPaternoEsObligatorio() throws Exception {
        HttpResponse<String> respuesta = post("/api/v1/visitantes", """
                { "nombre": "Sin", "apellidoMaterno": "Paterno", "placas": "", "residenteId": 1 }""");

        assertEquals(400, respuesta.statusCode());
        assertTrue(respuesta.body().contains("apellidoPaterno"), respuesta.body());
    }

    private HttpResponse<String> post(String ruta, String json) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta))
                .header("Authorization", basicAdmin())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String ruta) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta))
                .header("Authorization", basicAdmin())
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String basicAdmin() {
        return "Basic " + Base64.getEncoder().encodeToString("admin:admin-test".getBytes(StandardCharsets.UTF_8));
    }
}
