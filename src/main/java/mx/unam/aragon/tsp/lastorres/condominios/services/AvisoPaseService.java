package mx.unam.aragon.tsp.lastorres.condominios.services;

import java.time.format.DateTimeFormatter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseRechazadoEvento;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Correos;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;

/**
 * Avisa por correo al residente cuando la caseta rechaza uno de sus pases
 * (por ejemplo, porque la persona que lo traía no era la autorizada).
 *
 * Funciona igual que AvisoLlegadaService: sale después de confirmar la transacción y en otro hilo.
 * Es un aviso de seguridad, así que llega aunque el residente haya apagado los avisos de llegada;
 * solo se manda si tiene una cuenta activa con el correo verificado.
 */
@Service
public class AvisoPaseService {

    private static final Logger log = LoggerFactory.getLogger(AvisoPaseService.class);
    private static final DateTimeFormatter FORMATO_DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'a las' HH:mm");

    private final INotificacionService notificacionService;
    private final IUsuarioRepository usuarioRepository;

    public AvisoPaseService(INotificacionService notificacionService, IUsuarioRepository usuarioRepository) {
        this.notificacionService = notificacionService;
        this.usuarioRepository = usuarioRepository;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void paseRechazado(PaseRechazadoEvento evento) {
        try {
            if (!usuarioRepository.existsByResidente_IdAndActivoTrueAndCorreoVerificadoTrue(evento.residenteId())) {
                return;
            }
            notificacionService.enviarCorreo(evento.correoResidente(), evento.nombreResidente(),
                    "Se rechazó un pase de " + evento.nombreVisitante(),
                    Correos.plantilla("Se rechazó uno de tus pases", """
                            <p>Hola %s:</p>
                            <p>La caseta <strong>no dejó entrar</strong> a quien presentó el pase de
                            <strong>%s</strong> para el %s.</p>
                            <p><strong>Motivo:</strong> %s<br>
                            <strong>Hora:</strong> %s</p>
                            <p>El pase quedó cancelado. Si tu visita sí va a llegar, genera un pase nuevo
                            con «Generar Pase QR» en "Mis visitantes" y compártelo solo con esa persona.</p>
                            """.formatted(
                            Correos.seguro(evento.nombreResidente()),
                            Correos.seguro(evento.nombreVisitante()),
                            Correos.seguro(FORMATO_DIA.format(evento.fechaPase())),
                            Correos.seguro(evento.motivo()),
                            Correos.seguro(FORMATO_HORA.format(evento.fechaRechazo())))));
        } catch (RuntimeException e) {
            log.error("No se pudo avisar el pase rechazado al residente {}: {}", evento.residenteId(), e.getMessage());
        }
    }
}
