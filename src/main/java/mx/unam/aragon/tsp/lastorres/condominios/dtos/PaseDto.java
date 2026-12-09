package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Un pase en "Mis pases QR" del residente (la tabla y la página de cada pase).
 *
 * @param estado           Vigente, Programado, Usado, Cancelado, Rechazado o Vencido (igual que en el filtro)
 * @param descripcion      el estado explicado, por ejemplo "Válido el 10/12/2026" o "Usado el 08/12/2026 10:15"
 * @param motivo           por qué se rechazó o se canceló ("Lo cancelaste tú"); null si no aplica
 * @param canceladoPor     quién lo rechazó o canceló: "Guardia", "Admin" o "Tú"; null si no aplica
 * @param fechaCreacion    cuándo se generó
 * @param fechaUso         cuándo se entró con él; null si no se ha usado
 * @param fechaCancelacion cuándo se rechazó o canceló; null si no aplica
 * @param puedeCancelar    si todavía se puede cancelar (no se ha usado, ni cancelado, ni vencido)
 * @param abierto          si la visita ya abrió el enlace (el pase quedó ligado a su dispositivo)
 */
public record PaseDto(int id, String visitante, LocalDate fecha, String estado, String descripcion,
        String motivo, String canceladoPor, LocalDateTime fechaCreacion, LocalDateTime fechaUso,
        LocalDateTime fechaCancelacion, boolean puedeCancelar, boolean abierto) {

    /** Estados del filtro de la tabla, en este orden. */
    public static final java.util.List<String> ESTADOS =
            java.util.List.of("Vigente", "Programado", "Usado", "Cancelado", "Rechazado", "Vencido");

    /** Opciones del filtro de la columna Enlace. */
    public static final java.util.List<String> ENLACES = java.util.List.of("Abierto en un dispositivo", "Sin abrir");

    /** Columna Enlace: si la visita ya lo abrió; "—" si el pase ya no está activo. */
    public String enlace() {
        return !puedeCancelar ? "—" : (abierto ? "Abierto en un dispositivo" : "Sin abrir");
    }

    /** Para pintar la pastilla del estado: verde si sirve, gris si ya se usó o venció, rojo si se canceló o rechazó. */
    public String color() {
        return switch (estado) {
            case "Vigente", "Programado" -> "aprobada";
            case "Usado", "Vencido" -> "salio";
            default -> "rechazada";
        };
    }
}
