package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Registro de una entrada (y su salida) de un visitante en la caseta.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AccesoDto {
    private int id;
    private int visitanteId;
    private String visitante;
    /** Ejemplo: "Torre A - 101". */
    private String vivienda;
    private String torre;
    /** Número interior. */
    private String numero;
    private int piso;
    private String motivo;
    private LocalDateTime fechaEntrada;
    /** Vacío mientras el visitante sigue dentro. */
    private LocalDateTime fechaSalida;

    /**
     * true si esta salida se puede anular: es el acceso más reciente del visitante (no ha vuelto a
     * entrar) y el visitante sigue autorizado. Lo calcula AccesosBusinessLayer.
     */
    private boolean anulable;

    public boolean isDentro() {
        return fechaSalida == null;
    }
}
