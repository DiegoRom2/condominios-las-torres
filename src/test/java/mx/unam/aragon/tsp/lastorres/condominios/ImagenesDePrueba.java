package mx.unam.aragon.tsp.lastorres.condominios;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

/**
 * Imágenes hechas en memoria para las pruebas (no hay archivos de prueba en el repositorio).
 */
final class ImagenesDePrueba {

    /** Texto que se mete en el EXIF falso, como si fuera la ubicación GPS. */
    static final String GPS_FALSO = "GPS-19.4326N-99.1332W";

    private ImagenesDePrueba() {
    }

    /** Imagen con la mitad izquierda roja y la derecha azul. */
    static BufferedImage mitades(int ancho, int alto) {
        BufferedImage imagen = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = imagen.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, ancho / 2, alto);
        g.setColor(Color.BLUE);
        g.fillRect(ancho / 2, 0, ancho - ancho / 2, alto);
        g.dispose();
        return imagen;
    }

    static byte[] png(int ancho, int alto) {
        return codificar(mitades(ancho, alto), "png");
    }

    static byte[] jpeg(int ancho, int alto) {
        return codificar(mitades(ancho, alto), "jpeg");
    }

    /** PNG de ruido al azar: casi no se comprime, sirve para tener un archivo "pesado" pero válido. */
    static byte[] pngPesado(int lado) {
        BufferedImage imagen = new BufferedImage(lado, lado, BufferedImage.TYPE_INT_RGB);
        Random azar = new Random(42);
        for (int y = 0; y < lado; y++) {
            for (int x = 0; x < lado; x++) {
                imagen.setRGB(x, y, azar.nextInt(0xFFFFFF));
            }
        }
        return codificar(imagen, "png");
    }

    /**
     * JPEG con un bloque EXIF (APP1) que trae la orientación y un texto que hace de "ubicación GPS".
     *
     * @param intel true = orden de bytes "II" (little endian), false = "MM" (big endian)
     */
    static byte[] jpegConExif(int ancho, int alto, int orientacion, boolean intel) {
        byte[] jpeg = jpeg(ancho, alto);
        byte[] gps = GPS_FALSO.getBytes(StandardCharsets.US_ASCII);

        ByteBuffer tiff = ByteBuffer.allocate(8 + 2 + 12 + 4 + gps.length)
                .order(intel ? java.nio.ByteOrder.LITTLE_ENDIAN : java.nio.ByteOrder.BIG_ENDIAN);
        tiff.put((byte) (intel ? 'I' : 'M')).put((byte) (intel ? 'I' : 'M'));
        tiff.putShort((short) 42).putInt(8);                  // cabecera TIFF; IFD0 empieza en el byte 8
        tiff.putShort((short) 1);                             // una sola entrada
        tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1); // orientación, SHORT, 1 valor
        tiff.putShort((short) orientacion).putShort((short) 0);
        tiff.putInt(0);                                       // no hay más directorios
        tiff.put(gps);

        byte[] cabecera = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
        int largo = 2 + cabecera.length + tiff.capacity();

        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        salida.write(0xFF);
        salida.write(0xD8);                                   // SOI
        salida.write(0xFF);
        salida.write(0xE1);                                   // APP1
        salida.write(largo >> 8);
        salida.write(largo & 0xFF);
        salida.writeBytes(cabecera);
        salida.writeBytes(tiff.array());
        salida.write(jpeg, 2, jpeg.length - 2);               // el resto del JPEG original
        return salida.toByteArray();
    }

    /**
     * PNG que solo trae la cabecera y dice medir 10000x10000 (100 megapíxeles): una "bomba".
     * Si el sistema intentara decodificarla, fallaría; debe rechazarla con solo leer las medidas.
     */
    static byte[] pngGigante() {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        salida.writeBytes(new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A });
        ByteBuffer ihdr = ByteBuffer.allocate(13).putInt(10_000).putInt(10_000)
                .put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        trozo(salida, "IHDR", ihdr.array());
        trozo(salida, "IDAT", new byte[] { 0x78, (byte) 0x9C, 0x03, 0x00, 0x00, 0x00, 0x00, 0x01 });
        trozo(salida, "IEND", new byte[0]);
        return salida.toByteArray();
    }

    private static void trozo(ByteArrayOutputStream salida, String tipo, byte[] datos) {
        byte[] nombre = tipo.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(nombre);
        crc.update(datos);
        salida.writeBytes(ByteBuffer.allocate(4).putInt(datos.length).array());
        salida.writeBytes(nombre);
        salida.writeBytes(datos);
        salida.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    static BufferedImage leer(byte[] datos) {
        try {
            return ImageIO.read(new java.io.ByteArrayInputStream(datos));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean contiene(byte[] datos, String texto) {
        return new String(datos, StandardCharsets.ISO_8859_1).contains(texto);
    }

    private static byte[] codificar(BufferedImage imagen, String formato) {
        try {
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            ImageIO.write(imagen, formato, salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
