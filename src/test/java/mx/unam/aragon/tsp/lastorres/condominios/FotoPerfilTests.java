package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.CuentasBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ArchivoEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.UsuarioEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Archivos;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IArchivoRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IResidenteRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IViviendaRepository;

/**
 * Foto de perfil: validación, procesamiento, guardado en la tabla archivos y quién puede verla.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:fotos_test;DB_CLOSE_DELAY=-1",
                "ADMIN_PASSWORD=admin-test",
                "GUARDIA_PASSWORD=guardia-test"
        })
class FotoPerfilTests {

    private static final String CONTRASENA = "contrasena-foto";

    @LocalServerPort
    private int port;

    @Autowired
    private CuentasBusinessLayer cuentasBusinessLayer;

    @Autowired
    private IUsuarioRepository usuarioRepository;

    @Autowired
    private IArchivoRepository archivoRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private IResidenteRepository residenteRepository;

    @Autowired
    private IViviendaRepository viviendaRepository;

    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    @BeforeEach
    void preparar() {
        crearCuenta("vecina.foto");
        crearCuenta("otro.vecino");
    }

    @Test
    void laFotoSeGuardaEnLaTablaArchivosComoJpegDe256() {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.png(900, 500));

        ArchivoEntity archivo = fotoDe("vecina.foto");
        assertEquals("image/jpeg", archivo.getTipo());
        assertEquals("image/jpeg", Archivos.detectarTipo(archivo.getDatos()));
        BufferedImage imagen = ImagenesDePrueba.leer(archivo.getDatos());
        assertEquals(256, imagen.getWidth());
        assertEquals(256, imagen.getHeight());
    }

    @Test
    void laFotoGuardadaNoTraeLaUbicacionGps() {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.jpegConExif(600, 600, 6, false));

        byte[] datos = fotoDe("vecina.foto").getDatos();
        assertFalse(ImagenesDePrueba.contiene(datos, "Exif"));
        assertFalse(ImagenesDePrueba.contiene(datos, ImagenesDePrueba.GPS_FALSO));
    }

    @Test
    void aceptaFotosDeMasDe2MbPorqueSuLimiteEsDe8() {
        byte[] pesada = ImagenesDePrueba.pngPesado(1000);
        assertTrue(pesada.length > Archivos.TAMANO_MAXIMO, "la prueba necesita una foto de más de 2 MB");

        cuentasBusinessLayer.guardarFoto("vecina.foto", pesada);

        assertNotNull(usuario("vecina.foto").getFotoId());
    }

    @Test
    void rechazaFotosDeMasDe8Mb() {
        byte[] enorme = Arrays.copyOf(ImagenesDePrueba.jpeg(10, 10), Archivos.TAMANO_MAXIMO_FOTO + 1);

        ReglaNegocioException e = assertThrows(ReglaNegocioException.class,
                () -> cuentasBusinessLayer.guardarFoto("vecina.foto", enorme));
        assertTrue(e.getMessage().contains("8 MB"));
    }

    @Test
    void rechazaPdfAunqueSeaUnArchivoPermitidoParaComprobantes() {
        byte[] pdf = "%PDF-1.4\n%prueba".getBytes(StandardCharsets.US_ASCII);

        assertThrows(ReglaNegocioException.class, () -> cuentasBusinessLayer.guardarFoto("vecina.foto", pdf));
    }

    @Test
    void rechazaArchivosQueNoSonImagenAunqueSeLlamenFotoJpg() {
        byte[] texto = "no soy una imagen".getBytes(StandardCharsets.US_ASCII);

        assertThrows(ReglaNegocioException.class, () -> cuentasBusinessLayer.guardarFoto("vecina.foto", texto));
    }

    @Test
    void rechazaImagenesDeMasDe40Megapixeles() {
        assertThrows(ReglaNegocioException.class,
                () -> cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.pngGigante()));
    }

    @Test
    void alCambiarLaFotoSeBorraLaAnterior() {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.png(300, 300));
        Integer primera = usuario("vecina.foto").getFotoId();

        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.jpeg(300, 300));

        assertFalse(archivoRepository.existsById(primera));
        assertTrue(archivoRepository.existsById(usuario("vecina.foto").getFotoId()));
    }

    @Test
    void quitarLaFotoLaBorraDeLaBase() {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.png(300, 300));
        Integer foto = usuario("vecina.foto").getFotoId();

        cuentasBusinessLayer.quitarFoto("vecina.foto");

        assertNull(usuario("vecina.foto").getFotoId());
        assertFalse(archivoRepository.existsById(foto));
    }

    @Test
    void laFotoLaVenSuDuenoElAdminYElGuardia() throws Exception {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.png(300, 300));
        String ruta = "/cuentas/" + usuario("vecina.foto").getId() + "/foto";

        for (String[] quien : new String[][] {
                { "vecina.foto", CONTRASENA }, { "admin", "admin-test" }, { "guardia", "guardia-test" } }) {
            HttpResponse<byte[]> respuesta = get(ruta, quien[0], quien[1]);
            assertEquals(200, respuesta.statusCode(), quien[0] + " debe poder verla");
            assertEquals("image/jpeg", respuesta.headers().firstValue("Content-Type").orElse(""));
            assertEquals("image/jpeg", Archivos.detectarTipo(respuesta.body()));
        }
    }

    @Test
    void otroResidenteNoPuedeVerLaFoto() throws Exception {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.png(300, 300));
        String ruta = "/cuentas/" + usuario("vecina.foto").getId() + "/foto";

        assertEquals(404, get(ruta, "otro.vecino", CONTRASENA).statusCode());
    }

    @Test
    void sinSesionSeMandaAlLogin() throws Exception {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.png(300, 300));
        String ruta = "/cuentas/" + usuario("vecina.foto").getId() + "/foto";

        HttpResponse<byte[]> respuesta = http.send(HttpRequest.newBuilder(url(ruta)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());

        assertEquals(302, respuesta.statusCode());
        assertTrue(respuesta.headers().firstValue("Location").orElse("").endsWith("/login"));
    }

    @Test
    void laFotoSePuedeGuardarCincoMinutosSoloEnElNavegador() throws Exception {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.png(300, 300));

        String cache = get("/cuentas/" + usuario("vecina.foto").getId() + "/foto", "vecina.foto", CONTRASENA)
                .headers().firstValue("Cache-Control").orElse("");

        assertTrue(cache.contains("max-age=300"), cache);
        assertTrue(cache.contains("private"), cache);
        assertFalse(cache.contains("no-store"), cache);
    }

    @Test
    void cuentaSinFotoResponde404() throws Exception {
        cuentasBusinessLayer.quitarFoto("otro.vecino");

        assertEquals(404, get("/cuentas/" + usuario("otro.vecino").getId() + "/foto", "admin", "admin-test").statusCode());
    }

    @Test
    void miCuentaDelResidenteMuestraFotoYAvisos() throws Exception {
        cuentasBusinessLayer.guardarFoto("vecina.foto", ImagenesDePrueba.png(300, 300));

        String html = texto(get("/mi-cuenta", "vecina.foto", CONTRASENA));

        // Dos botones: uno abre la cámara ("capture") y el otro la galería
        assertTrue(html.contains("capture=\"user\""), "botón para tomar la foto con la cámara");
        assertTrue(html.contains("id=\"fotoGaleria\" name=\"foto\""), "botón para elegir de la galería");
        assertTrue(html.contains("accept=\"image/*\""));
        assertTrue(html.contains("/cuentas/" + usuario("vecina.foto").getId() + "/foto?v="), "foto en la pantalla o la barra");
        assertTrue(html.contains("Avisos por correo"));
    }

    @Test
    void miCuentaDelGuardiaNoMuestraAvisosDeLlegada() throws Exception {
        HttpResponse<byte[]> respuesta = get("/mi-cuenta", "guardia", "guardia-test");

        assertEquals(200, respuesta.statusCode());
        assertTrue(texto(respuesta).contains("Foto de perfil"));
        assertFalse(texto(respuesta).contains("Avisos por correo"));
    }

    @Test
    void laListaDeResidentesDelAdminMuestraLaFotoDeQuienTieneCuenta() throws Exception {
        if (!usuarioRepository.existsByUsuarioIgnoreCase("residente.con.foto")) {
            ResidenteEntity residente = residenteRepository.save(new ResidenteEntity("Carla", "Ibarra", "", "carla@ejemplo.com",
                    "5500000000", viviendaRepository.findAll().get(0)));
            UsuarioEntity cuenta = new UsuarioEntity("residente.con.foto", passwordEncoder.encode(CONTRASENA),
                    "Carla Ibarra", "RESIDENTE");
            cuenta.setResidente(residente);
            usuarioRepository.save(cuenta);
        }
        cuentasBusinessLayer.guardarFoto("residente.con.foto", ImagenesDePrueba.png(300, 300));

        String html = texto(get("/residentes", "admin", "admin-test"));

        // Nombre y apellidos van en columnas separadas; la foto sale junto al nombre
        assertTrue(html.contains("<span>Carla</span>"), html);
        assertTrue(html.contains("<td>Ibarra</td>"));
        assertTrue(html.contains("/cuentas/" + usuario("residente.con.foto").getId() + "/foto?v="));
    }

    // ------------------------------------------------------------------

    private static String texto(HttpResponse<byte[]> respuesta) {
        assertEquals(200, respuesta.statusCode());
        return new String(respuesta.body(), StandardCharsets.UTF_8);
    }

    private void crearCuenta(String nombre) {
        if (!usuarioRepository.existsByUsuarioIgnoreCase(nombre)) {
            usuarioRepository.save(new UsuarioEntity(nombre, passwordEncoder.encode(CONTRASENA), nombre, "RESIDENTE"));
        }
    }

    private UsuarioEntity usuario(String nombre) {
        return usuarioRepository.findByUsuarioAndActivoTrue(nombre).orElseThrow();
    }

    private ArchivoEntity fotoDe(String nombre) {
        return archivoRepository.findById(usuario(nombre).getFotoId()).orElseThrow();
    }

    private HttpResponse<byte[]> get(String ruta, String usuario, String contrasena) throws Exception {
        String basic = Base64.getEncoder().encodeToString((usuario + ":" + contrasena).getBytes(StandardCharsets.UTF_8));
        return http.send(HttpRequest.newBuilder(url(ruta)).header("Authorization", "Basic " + basic).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }

    private URI url(String ruta) {
        return URI.create("http://localhost:" + port + ruta);
    }
}
