package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Códigos que cambian cada pocos segundos, para el QR dinámico de los pases.
 *
 * Es la misma idea que TOTP (las apps de verificación en dos pasos):
 *     código = HMAC-SHA256(clave secreta, id del pase + número de intervalo)
 * donde el intervalo es la hora actual dividida entre 30 segundos. Cada 30 segundos el número de
 * intervalo cambia y, con él, el código.
 *
 * Diferencia con TOTP: aquí el código lo calcula SIEMPRE el servidor (la página de la visita se lo
 * pide cada vez que cambia), así que la clave nunca sale del servidor ni depende de la hora del celular.
 *
 * La clave se toma de la variable de entorno PASES_SECRETO; si no existe, se genera una al azar al
 * arrancar (si el servidor se reinicia, los QR en pantalla cambian en el siguiente intervalo y listo).
 */
@Component
public class CodigosTemporales {

    private final byte[] clave;
    private final int segundosPorCodigo;

    public CodigosTemporales(@Value("${PASES_SECRETO:}") String secreto,
            @Value("${pases.segundos-por-codigo:30}") int segundosPorCodigo) {
        if (secreto == null || secreto.isBlank()) {
            this.clave = new byte[32];
            new SecureRandom().nextBytes(this.clave);
        } else {
            this.clave = secreto.getBytes(StandardCharsets.UTF_8);
        }
        this.segundosPorCodigo = segundosPorCodigo;
    }

    /** Número del intervalo actual (cambia cada segundosPorCodigo). */
    public long intervaloActual() {
        return Instant.now().getEpochSecond() / segundosPorCodigo;
    }

    /** Cuántos segundos le quedan al código actual antes de cambiar. */
    public int segundosRestantes() {
        return segundosPorCodigo - (int) (Instant.now().getEpochSecond() % segundosPorCodigo);
    }

    /** El código de un pase en un intervalo: 12 caracteres seguros para URL. */
    public String codigo(int paseId, long intervalo) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(clave, "HmacSHA256"));
            byte[] firma = hmac.doFinal((paseId + ":" + intervalo).getBytes(StandardCharsets.UTF_8));
            // 9 bytes = 72 bits: imposible de adivinar en 30 segundos
            return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(firma, 9));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 no está disponible", e);
        }
    }

    /** El código de un pase ahora mismo. */
    public String codigoActual(int paseId) {
        return codigo(paseId, intervaloActual());
    }

    /**
     * ¿El código es de este pase y de alguno de los últimos intervalos?
     *
     * @param intervalosAtras cuántos intervalos anteriores se aceptan además del actual
     *                        (1 = hasta 60 s de antigüedad con intervalos de 30 s)
     */
    public boolean esValido(int paseId, String codigo, int intervalosAtras) {
        if (codigo == null || codigo.length() != 12) {
            return false;
        }
        byte[] recibido = codigo.getBytes(StandardCharsets.UTF_8);
        long actual = intervaloActual();
        boolean valido = false;
        for (int i = 0; i <= intervalosAtras; i++) {
            // MessageDigest.isEqual tarda lo mismo aunque los códigos difieran al principio:
            // así no se puede adivinar el código midiendo cuánto tarda en responder
            valido |= MessageDigest.isEqual(recibido, codigo(paseId, actual - i).getBytes(StandardCharsets.UTF_8));
        }
        return valido;
    }
}
