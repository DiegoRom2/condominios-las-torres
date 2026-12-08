package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import lombok.AllArgsConstructor;
import lombok.Getter;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Nombres;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Telefonos;

/**
 * Persona que vive en una vivienda del condominio.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ResidenteDto {
    private int id;
    private String nombre;
    private String apellidoPaterno;
    /** Vacío si no tiene. */
    private String apellidoMaterno;
    private String correo;
    private String telefono;
    private int viviendaId;
    /** Ejemplo: "Torre A - 101" */
    private String vivienda;
    private String torre;
    /** Número interior. */
    private String numero;
    private int piso;

    /** Teléfono con lada de México, por ejemplo "+52 55 1122 3344" (en la base se guardan solo los 10 dígitos). */
    public String getTelefonoConLada() {
        return Telefonos.conLada(telefono);
    }

    /** Nombre y apellidos juntos, para mostrarlo en una sola línea. */
    public String getNombreCompleto() {
        return Nombres.completo(nombre, apellidoPaterno, apellidoMaterno);
    }
}
