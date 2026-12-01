package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.time.LocalDate;

/**
 * Lo que ve la visita al abrir el enlace de su pase.
 *
 * @param estado   SIN_ABRIR (todavía no se liga a ningún celular), OTRO_CELULAR, NO_EXISTE,
 *                 o el estado del pase: VIGENTE, PROGRAMADO, USADO, CANCELADO, CADUCADO, SIN_AUTORIZACION
 * @param qr       imagen del QR actual (data URL); solo si el pase es para hoy y es el celular correcto
 * @param segundos cuántos segundos le quedan al QR antes de cambiar
 */
public record PaseVisitanteDto(String estado, String mensaje, String visitante, String vivienda, LocalDate fecha,
        String qr, int segundos) {

    public static PaseVisitanteDto noExiste() {
        return new PaseVisitanteDto("NO_EXISTE",
                "Este enlace no es válido. Revisa que lo hayas copiado completo o pide uno nuevo a quien te invitó.",
                null, null, null, null, 0);
    }
}
