package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Getter;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Nombres;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Telefonos;

/**
 * Solicitud de cuenta de residente, como la ve la administración.
 * Nunca incluye la contraseña.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class SolicitudDto {
    private int id;
    private String nombre;
    private String apellidoPaterno;
    /** Vacío si no tiene. */
    private String apellidoMaterno;
    private String correo;
    private String telefono;

    /** Teléfono con lada de México, por ejemplo "+52 55 1122 3344". */
    public String getTelefonoConLada() {
        return Telefonos.conLada(telefono);
    }
    private String vivienda;
    private String usuario;
    private String estado;
    private LocalDateTime fechaSolicitud;
    private LocalDateTime fechaRevision;
    private String revisadoPor;
    private String motivoRechazo;
    private String comprobanteNombre;
    /** Si ya existe un residente con ese correo, a quién se ligará la cuenta al aprobar. */
    private String residenteExistente;
    /** Solo en solicitudes aprobadas: true si la persona todavía no abre su enlace de activación. */
    private boolean pendienteActivacion;
    /** La vivienda por partes, para las columnas Torre y Número interior (y el filtro por piso). */
    private String torre;
    private String numero;
    private int piso;

    /** "Aprobada" o "Rechazada" (o "Pendiente"), como se muestra en la tabla. */
    public String getEstadoTexto() {
        return estado == null ? "" : estado.charAt(0) + estado.substring(1).toLowerCase();
    }

    public boolean isPendiente() {
        return "PENDIENTE".equals(estado);
    }

    /** Nombre y apellidos juntos, para mostrarlo en una sola línea. */
    public String getNombreCompleto() {
        return Nombres.completo(nombre, apellidoPaterno, apellidoMaterno);
    }
}
