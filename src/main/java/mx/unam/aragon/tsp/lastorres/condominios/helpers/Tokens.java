package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Tokens para los enlaces de activación de cuenta.
 *
 * El token son 32 bytes al azar (256 bits) de SecureRandom: imposible de adivinar.
 * En la base se guarda su SHA-256. No se usa BCrypt porque hay que poder buscar el token
 * por su hash, y con 256 bits de azar no hace falta un hash lento.
 */
public final class Tokens {

    private static final SecureRandom AZAR = new SecureRandom();

    private Tokens() {
    }

    /** Token nuevo, seguro para ponerlo en una URL (Base64 URL, sin relleno). */
    public static String generar() {
        byte[] bytes = new byte[32];
        AZAR.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 del token en hexadecimal; es lo que se guarda en la base. */
    public static String hash(String token) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // Toda JVM trae SHA-256; si faltara, no hay forma segura de seguir
            throw new IllegalStateException("SHA-256 no está disponible", e);
        }
    }
}
