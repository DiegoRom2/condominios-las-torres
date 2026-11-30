package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import mx.unam.aragon.tsp.lastorres.condominios.helpers.Archivos;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Imagenes;

/**
 * Pruebas del procesamiento de fotos de perfil (sin Spring ni base de datos).
 */
class ImagenesTests {

    @Test
    void pngRectangularSaleComoJpegDe256x256() {
        byte[] foto = Imagenes.fotoDePerfil(ImagenesDePrueba.png(800, 600));

        assertEquals("image/jpeg", Archivos.detectarTipo(foto));
        BufferedImage imagen = ImagenesDePrueba.leer(foto);
        assertEquals(256, imagen.getWidth());
        assertEquals(256, imagen.getHeight());
    }

    @Test
    void imagenChicaTambienSaleDe256x256() {
        BufferedImage imagen = ImagenesDePrueba.leer(Imagenes.fotoDePerfil(ImagenesDePrueba.jpeg(100, 120)));
        assertEquals(256, imagen.getWidth());
        assertEquals(256, imagen.getHeight());
    }

    @Test
    void seBorranLosMetadatosExifConLaUbicacion() {
        byte[] original = ImagenesDePrueba.jpegConExif(400, 400, 1, false);
        assertTrue(ImagenesDePrueba.contiene(original, "Exif"), "la prueba necesita un JPEG con EXIF");
        assertTrue(ImagenesDePrueba.contiene(original, ImagenesDePrueba.GPS_FALSO));

        byte[] foto = Imagenes.fotoDePerfil(original);

        assertFalse(ImagenesDePrueba.contiene(foto, "Exif"));
        assertFalse(ImagenesDePrueba.contiene(foto, ImagenesDePrueba.GPS_FALSO));
    }

    @Test
    void orientacion6GiraLaFoto90GradosALaDerecha() {
        // Guardada: izquierda roja, derecha azul. Girada a la derecha: arriba roja, abajo azul.
        BufferedImage foto = ImagenesDePrueba.leer(
                Imagenes.fotoDePerfil(ImagenesDePrueba.jpegConExif(400, 400, 6, false)));

        assertTrue(esRojo(foto.getRGB(128, 30)), "arriba debe quedar rojo");
        assertTrue(esAzul(foto.getRGB(128, 225)), "abajo debe quedar azul");
    }

    @Test
    void orientacion3EnOrdenIntelGiraLaFoto180Grados() {
        // Girada 180°: izquierda azul, derecha roja
        BufferedImage foto = ImagenesDePrueba.leer(
                Imagenes.fotoDePerfil(ImagenesDePrueba.jpegConExif(400, 400, 3, true)));

        assertTrue(esAzul(foto.getRGB(30, 128)), "izquierda debe quedar azul");
        assertTrue(esRojo(foto.getRGB(225, 128)), "derecha debe quedar roja");
    }

    @Test
    void sinOrientacionLaFotoNoSeGira() {
        BufferedImage foto = ImagenesDePrueba.leer(Imagenes.fotoDePerfil(ImagenesDePrueba.jpeg(400, 400)));

        assertTrue(esRojo(foto.getRGB(30, 128)));
        assertTrue(esAzul(foto.getRGB(225, 128)));
    }

    @Test
    void rechazaImagenesDeMasDe40MegapixelesSinDecodificarlas() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Imagenes.fotoDePerfil(ImagenesDePrueba.pngGigante()));
        assertTrue(e.getMessage().contains("40 megapíxeles"));
    }

    @Test
    void rechazaArchivosDanados() {
        byte[] danado = ImagenesDePrueba.jpeg(200, 200);
        byte[] recortado = java.util.Arrays.copyOf(danado, 40); // la firma es de JPEG, pero no hay imagen
        assertThrows(IllegalArgumentException.class, () -> Imagenes.fotoDePerfil(recortado));
    }

    private static boolean esRojo(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return r > 200 && g < 60 && b < 60;
    }

    private static boolean esAzul(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return b > 200 && r < 60 && g < 60;
    }
}
