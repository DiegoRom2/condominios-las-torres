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
        assertEquals(List.of("El número interior lleva solo números, máximo 3."),
                viviendasBusinessLayer.buscar(Consulta.de(Map.of("numero", "abc"))).invalidos());
        assertEquals(List.of("No hay ningún número interior con «999»."),
                viviendasBusinessLayer.buscar(Consulta.de(Map.of("numero", "999"))).invalidos());
        assertEquals(List.of("No hay viviendas en el piso 9."),
                viviendasBusinessLayer.buscar(Consulta.de(Map.of("piso", "9"))).invalidos());
        assertEquals(List.of("El piso es un número del 1 al 9."),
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

    @Test
    void todasLasTablasTraenFlechitasYAgrupanLaVivienda() throws Exception {
        for (String ruta : List.of("/bitacora", "/visitantes", "/residentes", "/viviendas", "/caseta", "/solicitudes")) {
            HttpResponse<String> respuesta = get(ruta, "admin:admin-test");
            assertEquals(200, respuesta.statusCode(), ruta);
            if (respuesta.body().contains("<table")) {
                assertTrue(respuesta.body().contains("details class=\"flechita"), ruta + " sin flechitas");
                assertTrue(respuesta.body().contains(">Vivienda</th>"), ruta + " sin el grupo Vivienda");
            }
        }
        // Casillas "Solo sin ..." y campos que solo dejan escribir una letra o 3 números
        String visitantes = get("/visitantes", "admin:admin-test").body();
        assertTrue(visitantes.contains("Solo sin apellido materno") && visitantes.contains("Solo sin placas"));
        assertTrue(visitantes.contains("data-solo=\"letra\"") && visitantes.contains("data-solo=\"numero3\""));
        // Exportar con los colores de su logo
        assertTrue(visitantes.contains("boton-pdf") && visitantes.contains("boton-excel"));
    }

    @Test
    void laBitacoraFiltraPorRangoDeHorasYTraeElDiaDeHoy() throws Exception {
        String sinFiltro = get("/bitacora", "guardia:guardia-test").body();
        String hoy = java.time.LocalDate.now(java.time.ZoneId.of("America/Mexico_City")).toString();
        assertTrue(sinFiltro.contains("name=\"entrada\" value=\"" + hoy + "\""), "el día de la hora trae hoy");
        assertTrue(sinFiltro.contains("name=\"entradaDesde\"") && sinFiltro.contains("name=\"salidaHasta\""));

        HttpResponse<String> respuesta = get("/bitacora?entrada=2026-01-10&entradaDesde=22&entradaHasta=2", "guardia:guardia-test");
        assertEquals(200, respuesta.statusCode());
        assertTrue(respuesta.body().contains("Entrada: 10/01/2026 de 22:00 a 02:59 del día siguiente"), respuesta.body());
        assertTrue(get("/bitacora?entradaDesde=30", "guardia:guardia-test").body().contains("La hora debe ir de 00:00 a 23:00."));
    }

    @Test
    void solicitudesSeAbrenDesdeResidentesYCadaTablaTieneSusFiltros() throws Exception {
        assertEquals(200, get("/solicitudes?p-nombre=zz&r-estado=Aprobada&r-orden=nombre", "admin:admin-test").statusCode());
        // El menú "Viviendas" ya no trae Solicitudes: el botón está en Residentes, debajo de "Nuevo residente"
        String residentes = get("/residentes", "admin:admin-test").body();
        String visitantes = get("/visitantes", "admin:admin-test").body();
        assertEquals(1, residentes.split("href=\"/solicitudes\"", -1).length - 1);
        assertFalse(visitantes.contains("href=\"/solicitudes\""));
    }

    @Test
    void siFallaAutorizarUnaEntradaLasFlechitasRegresanALaCaseta() throws Exception {
        HttpResponse<String> respuesta = HttpClient.newHttpClient().send(
                peticion("/caseta/entrada?orden=visitante&dir=desc", "guardia:guardia-test"), HttpResponse.BodyHandlers.ofString());
        assertEquals(302, respuesta.statusCode());
        assertTrue(respuesta.headers().firstValue("Location").orElse("").endsWith("/caseta?orden=visitante&dir=desc"));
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
