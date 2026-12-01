package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * Pase recién creado. Es la única vez que existe el código en claro: se usa para dibujar el QR
 * que el residente descarga y le manda a su visita. En la base solo queda su hash.
 */
public record PaseNuevoDto(int id, String visitante, LocalDate fecha, String codigo) implements Serializable {
}
