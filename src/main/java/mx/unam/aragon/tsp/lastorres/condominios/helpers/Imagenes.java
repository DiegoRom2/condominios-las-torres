package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

/**
 * Prepara las fotos de perfil.
 *
 * La foto se recorta al centro en cuadrado, se reduce a 256x256 y se vuelve a codificar como JPEG.
 * Al codificarla de nuevo se pierden TODOS los metadatos del archivo original (EXIF), entre ellos
 * la ubicación GPS donde se tomó, que muchos celulares guardan sin avisar.
 *
 * Antes de perderlos se lee una sola etiqueta del EXIF, la orientación, porque los celulares guardan
 * la foto "acostada" y solo anotan cómo girarla; sin esto, la foto saldría de lado.
 */
public final class Imagenes {

    /** Ancho y alto de la foto de perfil. */
    public static final int LADO = 256;

    /** 40 megapíxeles: más que cualquier cámara de celular, y lo que el servidor aguanta en memoria. */
    public static final long PIXELES_MAXIMOS = 40_000_000L;

    private static final String NO_SE_PUDO_LEER = "No se pudo leer la imagen; prueba con otra foto PNG o JPG";

    private Imagenes() {
    }

    /**
     * Convierte la imagen subida (PNG o JPEG, ya validada con Archivos.detectarTipo) en la foto de perfil:
     * JPEG de 256x256, derecha y sin metadatos.
     *
     * @throws IllegalArgumentException con un mensaje para el usuario si la imagen no sirve
     */
    public static byte[] fotoDePerfil(byte[] datos) {
        BufferedImage cuadro = leerCuadroCentral(datos);
        BufferedImage chica = reescalar(cuadro, LADO);
        BufferedImage derecha = orientar(chica, orientacionExif(datos));
        return codificarJpeg(derecha);
    }

    /**
     * Lee solo el cuadro central de la imagen y, si es muy grande, la decodifica a menor resolución.
     * Las medidas se revisan ANTES de decodificar: un archivo pequeño puede declarar una imagen gigante
     * (una "bomba de descompresión") y acabarse la memoria del servidor.
     */
    private static BufferedImage leerCuadroCentral(byte[] datos) {
        try (ImageInputStream entrada = ImageIO.createImageInputStream(new ByteArrayInputStream(datos))) {
            Iterator<ImageReader> lectores = ImageIO.getImageReaders(entrada);
            if (!lectores.hasNext()) {
                throw new IllegalArgumentException(NO_SE_PUDO_LEER);
            }
            ImageReader lector = lectores.next();
            try {
                lector.setInput(entrada, true, true);
                int ancho = lector.getWidth(0);
                int alto = lector.getHeight(0);
                if (ancho <= 0 || alto <= 0) {
                    throw new IllegalArgumentException(NO_SE_PUDO_LEER);
                }
                if ((long) ancho * alto > PIXELES_MAXIMOS) {
                    throw new IllegalArgumentException("La foto es demasiado grande (máximo 40 megapíxeles)");
                }

                int lado = Math.min(ancho, alto);
                ImageReadParam parametros = lector.getDefaultReadParam();
                parametros.setSourceRegion(new Rectangle((ancho - lado) / 2, (alto - lado) / 2, lado, lado));
                // Leer 1 de cada "salto" píxeles: basta con unos 512 px para sacar una foto de 256
                int salto = Math.max(1, lado / (LADO * 2));
                parametros.setSourceSubsampling(salto, salto, 0, 0);

                BufferedImage imagen = lector.read(0, parametros);
                if (imagen == null) {
                    throw new IllegalArgumentException(NO_SE_PUDO_LEER);
                }
                return imagen;
            } finally {
                lector.dispose();
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Archivos dañados, JPEG en CMYK, etc.
            throw new IllegalArgumentException(NO_SE_PUDO_LEER, e);
        }
    }

    /** Reduce a la mitad varias veces hasta llegar al tamaño final: se ve mejor que reducir de golpe. */
    private static BufferedImage reescalar(BufferedImage origen, int lado) {
        BufferedImage actual = origen;
        int tamano = origen.getWidth();
        do {
            tamano = Math.max(lado, tamano / 2);
            actual = dibujar(actual, tamano);
        } while (tamano > lado);
        return actual;
    }

    /** Dibuja la imagen en un cuadro RGB del tamaño pedido; las partes transparentes de un PNG quedan blancas. */
    private static BufferedImage dibujar(BufferedImage origen, int lado) {
        BufferedImage destino = new BufferedImage(lado, lado, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = destino.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, lado, lado);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(origen, 0, 0, lado, lado, null);
        } finally {
            g.dispose();
        }
        return destino;
    }

    /**
     * Gira o voltea la imagen (cuadrada) según la orientación EXIF (1 a 8).
     * Se hace después de reducirla, así solo se mueven 256x256 píxeles. Como el recorte es al centro
     * y en cuadrado, da lo mismo girar antes o después de recortar.
     */
    static BufferedImage orientar(BufferedImage imagen, int orientacion) {
        if (orientacion < 2 || orientacion > 8) {
            return imagen;
        }
        int n = imagen.getWidth();
        int ultimo = n - 1;
        BufferedImage destino = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int rgb = imagen.getRGB(x, y);
                switch (orientacion) {
                    case 2 -> destino.setRGB(ultimo - x, y, rgb);          // espejo horizontal
                    case 3 -> destino.setRGB(ultimo - x, ultimo - y, rgb); // girar 180°
                    case 4 -> destino.setRGB(x, ultimo - y, rgb);          // espejo vertical
                    case 5 -> destino.setRGB(y, x, rgb);                   // transponer
                    case 6 -> destino.setRGB(ultimo - y, x, rgb);          // girar 90° a la derecha
                    case 7 -> destino.setRGB(ultimo - y, ultimo - x, rgb); // transponer al revés
                    default -> destino.setRGB(y, ultimo - x, rgb);         // 8: girar 90° a la izquierda
                }
            }
        }
        return destino;
    }

    private static byte[] codificarJpeg(BufferedImage imagen) {
        ImageWriter escritor = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ImageOutputStream flujo = ImageIO.createImageOutputStream(salida)) {
            escritor.setOutput(flujo);
            ImageWriteParam parametros = escritor.getDefaultWriteParam();
            parametros.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            parametros.setCompressionQuality(0.85f);
            // Sin metadatos (el null): el archivo nuevo no lleva EXIF
            escritor.write(null, new IIOImage(imagen, null, null), parametros);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo guardar la imagen", e);
        } finally {
            escritor.dispose();
        }
        return salida.toByteArray();
    }

    // ------------------------------------------------------------------
    // Lectura de la orientación EXIF (sin librerías externas)
    // ------------------------------------------------------------------

    /**
     * Busca la etiqueta de orientación (0x0112) en el bloque EXIF de un JPEG.
     * Regresa 1 (normal) si no es JPEG, no hay EXIF o el bloque viene dañado.
     * Todas las posiciones se revisan contra el tamaño real, porque el archivo lo manda el usuario.
     */
    static int orientacionExif(byte[] datos) {
        if (datos == null || datos.length < 4 || u8(datos, 0) != 0xFF || u8(datos, 1) != 0xD8) {
            return 1;
        }
        int i = 2;
        while (i + 4 <= datos.length) {
            if (u8(datos, i) != 0xFF) {
                return 1;
            }
            int marcador = u8(datos, i + 1);
            if (marcador == 0xFF) {                    // bytes de relleno
                i++;
                continue;
            }
            if (marcador == 0x01 || (marcador >= 0xD0 && marcador <= 0xD8)) { // marcadores sin longitud
                i += 2;
                continue;
            }
            if (marcador == 0xDA || marcador == 0xD9) { // empiezan los datos de la imagen: ya no hay EXIF
                return 1;
            }
            int largo = u16(datos, i + 2, false);
            int inicio = i + 4;
            int fin = i + 2 + largo;
            if (largo < 2 || fin > datos.length) {
                return 1;
            }
            if (marcador == 0xE1 && esCabeceraExif(datos, inicio, fin)) {
                int orientacion = orientacionTiff(datos, inicio + 6, fin);
                if (orientacion > 0) {
                    return orientacion;
                }
            }
            i = fin;
        }
        return 1;
    }

    /** "Exif" seguido de dos bytes en cero. */
    private static boolean esCabeceraExif(byte[] d, int inicio, int fin) {
        return inicio + 6 <= fin
                && d[inicio] == 'E' && d[inicio + 1] == 'x' && d[inicio + 2] == 'i' && d[inicio + 3] == 'f'
                && d[inicio + 4] == 0 && d[inicio + 5] == 0;
    }

    /** Recorre el primer directorio (IFD0) del bloque TIFF buscando la orientación; 0 si no está. */
    private static int orientacionTiff(byte[] d, int tiff, int fin) {
        if (tiff + 8 > fin) {
            return 0;
        }
        boolean intel;
        if (d[tiff] == 'I' && d[tiff + 1] == 'I') {
            intel = true;                                  // little endian
        } else if (d[tiff] == 'M' && d[tiff + 1] == 'M') {
            intel = false;                                 // big endian
        } else {
            return 0;
        }
        long desplazamiento = u32(d, tiff + 4, intel);
        long ifd = tiff + desplazamiento;
        if (desplazamiento < 8 || ifd + 2 > fin) {
            return 0;
        }
        int entradas = u16(d, (int) ifd, intel);
        for (int k = 0; k < entradas; k++) {
            long entrada = ifd + 2 + 12L * k;
            if (entrada + 12 > fin) {
                return 0;
            }
            int e = (int) entrada;
            if (u16(d, e, intel) == 0x0112) {
                int tipo = u16(d, e + 2, intel);          // 3 = SHORT
                int valor = u16(d, e + 8, intel);
                return tipo == 3 && valor >= 1 && valor <= 8 ? valor : 0;
            }
        }
        return 0;
    }

    private static int u8(byte[] d, int i) {
        return d[i] & 0xFF;
    }

    private static int u16(byte[] d, int i, boolean intel) {
        return intel ? u8(d, i) | (u8(d, i + 1) << 8) : (u8(d, i) << 8) | u8(d, i + 1);
    }

    private static long u32(byte[] d, int i, boolean intel) {
        long a = u16(d, i, intel);
        long b = u16(d, i + 2, intel);
        return intel ? a | (b << 16) : (a << 16) | b;
    }
}
