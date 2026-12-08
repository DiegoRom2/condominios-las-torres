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
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.ResidentesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.VisitantesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.ViviendasBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.ResidenteDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.VisitanteDto;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;

/**
 * Las tablas de Bitácora, Visitantes, Residentes y Torres con sus flechitas, y los reportes con filtros.
 * Usa los datos de ejemplo (torres A y B).
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:filtros_test;DB_CLOSE_DELAY=-1",
                "ADMIN_PASSWORD=admin-test",
                "GUARDIA_PASSWORD=guardia-test"
        })
class FiltrosTablasTests {

    @LocalServerPort
    private int port;

    @MockitoBean
    private INotificacionService notificacionService;

    @Autowired
    private ResidentesBusinessLayer residentesBusinessLayer;

    @Autowired
    private VisitantesBusinessLayer visitantesBusinessLayer;

    @Autowired
    private ViviendasBusinessLayer viviendasBusinessLayer;

    @Test
    void residentesPorTorreYPiso() {
        List<ResidenteDto> torreB = residentesBusinessLayer.buscar(Consulta.de(Map.of("torre", "b"))).filas();
        assertFalse(torreB.isEmpty());
        assertTrue(torreB.stream().allMatch(r -> r.getTorre().equals("B")));

        List<ResidenteDto> piso1 = residentesBusinessLayer.buscar(Consulta.de(Map.of("piso", "1"))).filas();
        assertFalse(piso1.isEmpty());
        assertTrue(piso1.stream().allMatch(r -> r.getPiso() == 1));
    }

    @Test
    void visitantesOrdenadosPorApellidoPaterno() {
        List<VisitanteDto> filas = visitantesBusinessLayer
                .buscar(Consulta.de(Map.of("orden", "paterno", "dir", "desc"))).filas();
        for (int i = 1; i < filas.size(); i++) {
            assertTrue(filas.get(i - 1).getApellidoPaterno().compareToIgnoreCase(filas.get(i).getApellidoPaterno()) >= 0);
        }
    }

    @Test
    void torresConUnaTorreQueNoExisteEsDatoInvalido() {
        assertTrue(viviendasBusinessLayer.existeTorre("a"));
        assertFalse(viviendasBusinessLayer.existeTorre("Z"));
        assertEquals(List.of("No existe la torre «Z»."),
                viviendasBusinessLayer.buscar(Consulta.de(Map.of("torre", "Z"))).invalidos());
    }

    @Test
    void enTorresUnNumeroOPisoQueNoExisteTambienEsDatoInvalido() throws Exception {
        assertEquals(List.of("No hay ningún número interior con «abc»."),
                viviendasBusinessLayer.buscar(Consulta.de(Map.of("numero", "abc"))).invalidos());
        assertEquals(List.of("No hay viviendas en el piso 49."),
                viviendasBusinessLayer.buscar(Consulta.de(Map.of("piso", "49"))).invalidos());
        // Torre A y piso 2 existen por separado, pero juntos no: eso es "Sin resultados", no dato inválido
        var combinados = viviendasBusinessLayer.buscar(Consulta.de(Map.of("torre", "A", "piso", "2")));
        assertTrue(combinados.invalidos().isEmpty());
        assertTrue(combinados.isSinResultados());

        String html = get("/viviendas?numero=999", "admin:admin-test").body();
        assertTrue(html.contains("Ingresa un dato válido"));
    }

    @Test
    void laBitacoraMuestraSinResultadosYLaVentanaDeDatoInvalido() throws Exception {
        HttpResponse<String> respuesta = get("/bitacora?torre=Z", "guardia:guardia-test");
        assertEquals(200, respuesta.statusCode());
        assertTrue(respuesta.body().contains("Ingresa un dato válido"), "falta la ventana");
        assertTrue(respuesta.body().contains("No existe la torre «Z»."));
        assertTrue(respuesta.body().contains("Quitar filtros"));

        // Con solo un orden elegido también aparece "Quitar filtros", y regresa a la página sin nada
        String soloOrden = get("/bitacora?orden=visitante&dir=desc", "guardia:guardia-test").body();
        assertTrue(soloOrden.contains("Quitar filtros"));
        assertTrue(soloOrden.matches("(?s).*href=\"\\?\"><svg[^>]*>.*?</svg>Quitar filtros.*"), "el botón lleva a la página sin nada");
        assertFalse(get("/bitacora", "guardia:guardia-test").body().contains("Quitar filtros"));
    }

    @Test
    void lasPaginasConFlechitasCarganParaElAdmin() throws Exception {
        for (String ruta : List.of("/bitacora?orden=entrada&dir=asc", "/visitantes?orden=residente&numero=1",
                "/residentes?telefono=%2B52%2055&orden=correo", "/viviendas?orden=piso&dir=desc&torre=A")) {
            HttpResponse<String> respuesta = get(ruta, "admin:admin-test");
            assertEquals(200, respuesta.statusCode(), ruta);
            assertTrue(respuesta.body().contains("class=\"flechita"), ruta);
        }
        // Los botones de exportar llevan el mismo orden y filtros
        String visitantes = get("/visitantes?torre=A&orden=nombre", "admin:admin-test").body();
        assertTrue(visitantes.contains("/api/v1/reportes/visitantes/pdf?torre=A&amp;orden=nombre"), visitantes);
    }

    @Test
    void losReportesRespetanLosFiltros() throws Exception {
        HttpResponse<byte[]> pdf = getBytes("/api/v1/reportes/visitantes/pdf?torre=A&orden=nombre&dir=desc");
        assertEquals(200, pdf.statusCode());
        assertEquals("%PDF", new String(pdf.body(), 0, 4, StandardCharsets.ISO_8859_1));

        HttpResponse<byte[]> excel = getBytes("/api/v1/reportes/bitacora/excel?torre=Z");
        assertEquals(200, excel.statusCode());
        assertEquals("PK", new String(excel.body(), 0, 2, StandardCharsets.ISO_8859_1));
    }

    private HttpResponse<String> get(String ruta, String usuario) throws Exception {
        return HttpClient.newHttpClient().send(peticion(ruta, usuario), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<byte[]> getBytes(String ruta) throws Exception {
        return HttpClient.newHttpClient().send(peticion(ruta, "admin:admin-test"), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpRequest peticion(String ruta, String usuario) {
        String basic = Base64.getEncoder().encodeToString(usuario.getBytes(StandardCharsets.UTF_8));
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta))
                .header("Authorization", "Basic " + basic)
                .GET()
                .build();
    }
}
