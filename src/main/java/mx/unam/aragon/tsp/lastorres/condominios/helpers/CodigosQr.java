package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.Map;

import javax.imageio.ImageIO;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

/**
 * Dibuja códigos QR como imágenes PNG con la librería ZXing.
 */
public final class CodigosQr {

    /** Tamaño de la imagen en pixeles (cuadrada). */
    private static final int TAMANO = 480;

    private CodigosQr() {
    }

    /** PNG con el QR del texto (normalmente una URL). */
    public static byte[] png(String texto) {
        try {
            // Corrección de errores M: el QR se sigue leyendo aunque la imagen esté un poco dañada o borrosa.
            // Margen 2: el borde blanco que necesitan los lectores para encontrar el QR.
            BitMatrix matriz = new QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, TAMANO, TAMANO,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                            EncodeHintType.MARGIN, 2,
                            EncodeHintType.CHARACTER_SET, "UTF-8"));
            BufferedImage imagen = new BufferedImage(matriz.getWidth(), matriz.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < matriz.getHeight(); y++) {
                for (int x = 0; x < matriz.getWidth(); x++) {
                    imagen.setRGB(x, y, matriz.get(x, y) ? 0x000000 : 0xFFFFFF);
                }
            }
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            ImageIO.write(imagen, "png", salida);
            return salida.toByteArray();
        } catch (WriterException e) {
            throw new IllegalArgumentException("No se pudo generar el código QR", e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** El mismo PNG como "data URL", para ponerlo directo en un <img> sin guardarlo en ningún lado. */
    public static String dataUrl(String texto) {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png(texto));
    }
}
