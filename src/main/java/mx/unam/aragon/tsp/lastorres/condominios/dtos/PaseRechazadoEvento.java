package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Se publica cuando la caseta rechaza un pase (por ejemplo, la persona no era la autorizada).
 * Lo escucha AvisoPaseService para avisarle al residente por correo.
 */
public record PaseRechazadoEvento(int residenteId, String correoResidente, String nombreResidente,
        String nombreVisitante, LocalDate fechaPase, String motivo, LocalDateTime fechaRechazo) {
}
