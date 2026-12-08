package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import lombok.AllArgsConstructor;
import lombok.Getter;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Nombres;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Persona externa autorizada por un residente para entrar al condominio.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class VisitanteDto {
    private int id;
    private String nombre;
    private String apellidoPaterno;
    /** Vacío si no tiene. */
    private String apellidoMaterno;
    /** Placas del auto, si llega en vehículo (puede ir vacío). */
    private String placas;
    /** Residente que autoriza la visita. */
    private int residenteId;
    private String residente;
    private String vivienda;
    private String torre;
    /** Número interior. */
    private String numero;
    private int piso;

    /** Nombre y apellidos juntos, para mostrarlo en una sola línea. */
    public String getNombreCompleto() {
        return Nombres.completo(nombre, apellidoPaterno, apellidoMaterno);
    }
}
