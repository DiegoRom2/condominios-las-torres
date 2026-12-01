package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.time.LocalDate;

/**
 * Lo que ve el guardia al escanear un pase.
 *
 * @param valido  true solo si el pase es para hoy y no se ha usado ni cancelado
 * @param estado  VIGENTE, PROGRAMADO, USADO, CANCELADO, CADUCADO, SIN_AUTORIZACION o NO_EXISTE
 * @param mensaje el estado explicado para el guardia
 */
public record PaseCasetaDto(boolean valido, String estado, String mensaje, String visitante, String placas,
        String residente, String vivienda, LocalDate fecha) {

    public static PaseCasetaDto noExiste() {
        return new PaseCasetaDto(false, "NO_EXISTE",
                "Este pase no existe. Puede ser un QR falso o una foto incompleta del QR.",
                null, null, null, null, null);
    }
}
