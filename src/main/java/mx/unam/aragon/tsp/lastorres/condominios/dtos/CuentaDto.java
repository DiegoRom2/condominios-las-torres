package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Datos de la cuenta con sesión iniciada, para la pantalla "Mi cuenta".
 * Nunca incluye la contraseña.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class CuentaDto {
    private int id;
    private String usuario;
    private String nombre;
    /** ADMIN, GUARDIA o RESIDENTE. */
    private String rol;
    /** Solo residentes: correo al que llegan los avisos. */
    private String correo;
    private boolean avisosLlegada;
    /** Ruta de la foto de perfil, o null si no tiene. */
    private String urlFoto;

    public boolean isResidente() {
        return "RESIDENTE".equals(rol);
    }
}
