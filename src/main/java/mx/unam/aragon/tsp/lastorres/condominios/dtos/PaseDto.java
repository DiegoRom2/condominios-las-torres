package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.time.LocalDate;

/**
 * Un pase en la lista "Mis pases" del residente.
 *
 * @param estado        VIGENTE, PROGRAMADO, USADO, CANCELADO, CADUCADO o SIN_AUTORIZACION
 * @param descripcion   el estado explicado para mostrarlo en pantalla
 * @param puedeCancelar si todavía se puede cancelar (no se ha usado, ni cancelado, ni caducado)
 * @param abierto       si la visita ya abrió el enlace (el pase quedó ligado a su celular)
 */
public record PaseDto(int id, String visitante, LocalDate fecha, String estado, String descripcion,
        boolean puedeCancelar, boolean abierto) {
}
