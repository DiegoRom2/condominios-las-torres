package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.time.LocalDateTime;

/**
 * Aviso interno de que la caseta registró la entrada de un visitante.
 *
 * Lleva los datos ya copiados (no las entities) porque el correo se arma en otro hilo,
 * después de que la transacción terminó y la sesión de Hibernate ya se cerró.
 */
public record EntradaRegistradaEvento(
        int residenteId,
        String correoResidente,
        String nombreResidente,
        String nombreVisitante,
        String vivienda,
        String motivo,
        LocalDateTime fechaEntrada) {
}
