package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.ActivacionesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.SolicitudesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.RegistroDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.entities.TokenActivacionEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tokens;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.ITokenActivacionRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IViviendaRepository;

/**
 * Activación de cuentas con el enlace del correo.
 * El servicio de correos es un simulacro: así se puede leer el enlace que se habría enviado.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:activacion_test;DB_CLOSE_DELAY=-1",
                // Estas pruebas aprueban muchas solicitudes en la misma vivienda; el máximo se prueba en LimiteResidentesTests
                "condominio.maximo-residentes-por-vivienda=100",
                "ADMIN_PASSWORD=admin-test",
                "GUARDIA_PASSWORD=guardia-test"
        })
class ActivacionCuentaTests {

    private static final String CONTRASENA = "vecina-1234";
    private static final Pattern ENLACE = Pattern.compile("/activar\\?token=([A-Za-z0-9_-]+)");

    @LocalServerPort
    private int port;

    @MockitoBean
    private INotificacionService notificacionService;

    @Autowired
    private SolicitudesBusinessLayer solicitudesBusinessLayer;

    @Autowired
    private ActivacionesBusinessLayer activacionesBusinessLayer;

    @Autowired
    private ITokenActivacionRepository tokenRepository;

    @Autowired
    private IUsuarioRepository usuarioRepository;

    @Autowired
    private IViviendaRepository viviendaRepository;

    private HttpClient http;

    @BeforeEach
    void preparar() {
        when(notificacionService.enviarCorreo(anyString(), anyString(), anyString(), anyString())).thenReturn(true);
        http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .cookieHandler(new CookieManager())
                .build();
    }

    @Test
    void alAprobarLaCuentaQuedaSinActivarYNoPuedeIniciarSesion() throws Exception {
        int solicitudId = solicitudAprobada("vecina.uno", "uno@ejemplo.com");

        assertFalse(usuarioRepository.findByUsuarioAndActivoTrue("vecina.uno").orElseThrow().isCorreoVerificado());
        // HTTP Basic: 401 = la cuenta no sirve para iniciar sesión
        assertEquals(401, getConBasic("/api/v1/viviendas", "vecina.uno", CONTRASENA));
        assertTrue(solicitudesBusinessLayer.obtenerPorId(solicitudId).isPendienteActivacion());
    }

    @Test
    void elEnlaceDelCorreoActivaLaCuenta() throws Exception {
        int solicitudId = solicitudAprobada("vecina.dos", "dos@ejemplo.com");
        String token = ultimoToken("dos@ejemplo.com");

        assertEquals("vecina.dos", activacionesBusinessLayer.activar(token));

        assertTrue(usuarioRepository.findByUsuarioAndActivoTrue("vecina.dos").orElseThrow().isCorreoVerificado());
        // 403 = ya inició sesión, solo que un residente no tiene permiso en esa ruta de la API
        assertEquals(403, getConBasic("/api/v1/viviendas", "vecina.dos", CONTRASENA));
        assertFalse(solicitudesBusinessLayer.obtenerPorId(solicitudId).isPendienteActivacion());
    }

    @Test
    void elCorreoDeAprobacionTraeElEnlaceYNoDiceQueYaPuedeEntrar() {
        solicitudAprobada("vecina.tres", "tres@ejemplo.com");

        String html = ultimoCorreo("tres@ejemplo.com");
        assertTrue(html.contains("Activar mi cuenta"));
        assertTrue(html.contains("48 horas"));
        assertFalse(html.contains("Ya puedes iniciar sesión"));
    }

    @Test
    void enLaBaseSoloSeGuardaElHashDelToken() {
        solicitudAprobada("vecina.cuatro", "cuatro@ejemplo.com");
        String token = ultimoToken("cuatro@ejemplo.com");

        List<String> hashes = tokenRepository.findAll().stream().map(TokenActivacionEntity::getHash).toList();
        assertTrue(hashes.contains(Tokens.hash(token)));
        assertFalse(hashes.contains(token));
        assertEquals(64, Tokens.hash(token).length());
    }

    @Test
    void elTokenSirveUnaSolaVez() {
        solicitudAprobada("vecina.cinco", "cinco@ejemplo.com");
        String token = ultimoToken("cinco@ejemplo.com");

        activacionesBusinessLayer.activar(token);

        ReglaNegocioException e = assertThrows(ReglaNegocioException.class, () -> activacionesBusinessLayer.activar(token));
        assertEquals(ActivacionesBusinessLayer.ENLACE_INVALIDO, e.getMessage());
    }

    @Test
    void elTokenCaducadoNoSirve() {
        solicitudAprobada("vecina.seis", "seis@ejemplo.com");
        String token = ultimoToken("seis@ejemplo.com");

        TokenActivacionEntity entity = tokenRepository.findByHash(Tokens.hash(token)).orElseThrow();
        entity.setExpira(LocalDateTime.now().minusHours(49));
        tokenRepository.save(entity);

        assertFalse(activacionesBusinessLayer.esVigente(token));
        assertThrows(ReglaNegocioException.class, () -> activacionesBusinessLayer.activar(token));
        assertFalse(usuarioRepository.findByUsuarioAndActivoTrue("vecina.seis").orElseThrow().isCorreoVerificado());
    }

    @Test
    void elTokenCaducaEn48Horas() {
        solicitudAprobada("vecina.siete", "siete@ejemplo.com");
        TokenActivacionEntity entity = tokenRepository
                .findByHash(Tokens.hash(ultimoToken("siete@ejemplo.com"))).orElseThrow();

        assertEquals(48, java.time.Duration.between(entity.getFechaCreacion(), entity.getExpira()).toHours());
    }

    @Test
    void reenviarElEnlaceInvalidaTodosLosAnteriores() {
        int solicitudId = solicitudAprobada("vecina.ocho", "ocho@ejemplo.com");
        String primero = ultimoToken("ocho@ejemplo.com");
        solicitudesBusinessLayer.reenviarActivacion(solicitudId);
        String segundo = ultimoToken("ocho@ejemplo.com");
        solicitudesBusinessLayer.reenviarActivacion(solicitudId);
        String tercero = ultimoToken("ocho@ejemplo.com");

        assertNotEquals(primero, tercero);
        assertFalse(activacionesBusinessLayer.esVigente(primero));
        assertFalse(activacionesBusinessLayer.esVigente(segundo));
        assertThrows(ReglaNegocioException.class, () -> activacionesBusinessLayer.activar(primero));
        assertEquals("vecina.ocho", activacionesBusinessLayer.activar(tercero));
    }

    @Test
    void noSeReenviaElEnlaceDeUnaCuentaYaActivada() {
        int solicitudId = solicitudAprobada("vecina.nueve", "nueve@ejemplo.com");
        activacionesBusinessLayer.activar(ultimoToken("nueve@ejemplo.com"));

        assertThrows(ReglaNegocioException.class, () -> solicitudesBusinessLayer.reenviarActivacion(solicitudId));
    }

    @Test
    void abrirElEnlaceConGetNoGastaElToken() throws Exception {
        solicitudAprobada("vecina.diez", "diez@ejemplo.com");
        String token = ultimoToken("diez@ejemplo.com");

        HttpResponse<String> pagina = http.send(HttpRequest.newBuilder(url("/activar?token=" + token)).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, pagina.statusCode());
        assertTrue(pagina.body().contains("Activar mi cuenta"));
        assertTrue(activacionesBusinessLayer.esVigente(token));
        assertFalse(usuarioRepository.findByUsuarioAndActivoTrue("vecina.diez").orElseThrow().isCorreoVerificado());
    }

    @Test
    void elFormularioDeActivacionActivaLaCuentaConPost() throws Exception {
        solicitudAprobada("vecina.once", "once@ejemplo.com");
        String token = ultimoToken("once@ejemplo.com");
        String csrf = csrfDe("/activar?token=" + token);

        HttpResponse<String> respuesta = postFormulario("/activar", "token=" + token + "&_csrf=" + codificar(csrf));

        assertEquals(302, respuesta.statusCode());
        assertTrue(respuesta.headers().firstValue("Location").orElse("").endsWith("/login?activada"));
        assertTrue(usuarioRepository.findByUsuarioAndActivoTrue("vecina.once").orElseThrow().isCorreoVerificado());
    }

    @Test
    void elLoginAvisaQueFaltaActivarSoloConLaContrasenaCorrecta() throws Exception {
        solicitudAprobada("vecina.doce", "doce@ejemplo.com");

        assertTrue(intentarLogin("vecina.doce", CONTRASENA).endsWith("/login?sinActivar"));
        // Con otra contraseña no se revela nada sobre la cuenta
        assertTrue(intentarLogin("vecina.doce", "otra-contrasena").endsWith("/login?error"));
    }

    @Test
    void elDetalleDeLaSolicitudOfreceReenviarMientrasNoSeActive() throws Exception {
        int solicitudId = solicitudAprobada("vecina.trece", "trece@ejemplo.com");
        String ruta = "/solicitudes/" + solicitudId;

        assertTrue(paginaConBasic(ruta, "admin", "admin-test").contains("Reenviar enlace de activación"));

        activacionesBusinessLayer.activar(ultimoToken("trece@ejemplo.com"));
        assertFalse(paginaConBasic(ruta, "admin", "admin-test").contains("Reenviar enlace de activación"));
    }

    // ------------------------------------------------------------------

    private String paginaConBasic(String ruta, String usuario, String contrasena) throws Exception {
        String basic = Base64.getEncoder().encodeToString((usuario + ":" + contrasena).getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> respuesta = http.send(HttpRequest.newBuilder(url(ruta))
                .header("Authorization", "Basic " + basic).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, respuesta.statusCode());
        return respuesta.body();
    }

    /** Registra una solicitud como lo haría el formulario público y la aprueba. */
    private int solicitudAprobada(String usuario, String correo) {
        RegistroDtoIn dtoIn = new RegistroDtoIn();
        dtoIn.setNombre("Vecina");
        dtoIn.setApellidoPaterno("De Prueba");
        dtoIn.setCorreo(correo);
        dtoIn.setTelefono("5512345678");
        dtoIn.setViviendaId(viviendaRepository.findAll().get(0).getId());
        dtoIn.setUsuario(usuario);
        dtoIn.setContrasena(CONTRASENA);
        dtoIn.setConfirmarContrasena(CONTRASENA);

        int id = solicitudesBusinessLayer.registrar(dtoIn, "comprobante.png", ImagenesDePrueba.png(50, 50)).getId();
        solicitudesBusinessLayer.aprobar(id, "admin");
        return id;
    }

    private String ultimoCorreo(String correo) {
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(notificacionService, atLeastOnce()).enviarCorreo(eq(correo), anyString(), anyString(), html.capture());
        return html.getValue();
    }

    private String ultimoToken(String correo) {
        Matcher m = ENLACE.matcher(ultimoCorreo(correo));
        assertTrue(m.find(), "el correo debe traer el enlace de activación");
        return m.group(1);
    }

    private int getConBasic(String ruta, String usuario, String contrasena) throws Exception {
        String basic = Base64.getEncoder().encodeToString((usuario + ":" + contrasena).getBytes(StandardCharsets.UTF_8));
        return http.send(HttpRequest.newBuilder(url(ruta)).header("Authorization", "Basic " + basic).GET().build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    /** Inicia sesión con el formulario y regresa a dónde lo manda el sistema. */
    private String intentarLogin(String usuario, String contrasena) throws Exception {
        String csrf = csrfDe("/login");
        HttpResponse<String> respuesta = postFormulario("/login",
                "username=" + codificar(usuario) + "&password=" + codificar(contrasena) + "&_csrf=" + codificar(csrf));
        assertEquals(302, respuesta.statusCode());
        return respuesta.headers().firstValue("Location").orElse("");
    }

    /** Abre una página con formulario y saca su token CSRF (la cookie de sesión queda en el cliente). */
    private String csrfDe(String ruta) throws Exception {
        String html = http.send(HttpRequest.newBuilder(url(ruta)).GET().build(), HttpResponse.BodyHandlers.ofString()).body();
        Matcher m = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(html);
        assertTrue(m.find(), "la página debe traer el token CSRF");
        return m.group(1);
    }

    private HttpResponse<String> postFormulario(String ruta, String cuerpo) throws Exception {
        return http.send(HttpRequest.newBuilder(url(ruta))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI url(String ruta) {
        return URI.create("http://localhost:" + port + ruta);
    }

    private static String codificar(String texto) {
        return URLEncoder.encode(texto, StandardCharsets.UTF_8);
    }
}
