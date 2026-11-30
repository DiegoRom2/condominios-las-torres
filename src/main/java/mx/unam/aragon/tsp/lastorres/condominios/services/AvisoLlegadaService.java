package mx.unam.aragon.tsp.lastorres.condominios.services;

import java.time.format.DateTimeFormatter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.EntradaRegistradaEvento;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Correos;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;

/**
 * Avisa por correo al residente cuando llega uno de sus visitantes.
 *
 * - AFTER_COMMIT: solo se avisa si la entrada de verdad se guardó; si la transacción se
 *   deshace (por ejemplo, el visitante ya estaba dentro), no sale ningún correo.
 * - @Async: el correo se manda en otro hilo, para que el guardia no espere la respuesta de Brevo.
 *
 * Solo se avisa a residentes con una cuenta activa, con el correo verificado y con los avisos
 * encendidos. A los residentes sin cuenta no se les escribe: nadie confirmó que ese correo sea suyo.
 */
@Service
public class AvisoLlegadaService {

    private static final Logger log = LoggerFactory.getLogger(AvisoLlegadaService.class);
    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'a las' HH:mm");

    private final INotificacionService notificacionService;
    private final IUsuarioRepository usuarioRepository;

    public AvisoLlegadaService(INotificacionService notificacionService, IUsuarioRepository usuarioRepository) {
        this.notificacionService = notificacionService;
        this.usuarioRepository = usuarioRepository;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void entradaRegistrada(EntradaRegistradaEvento evento) {
        try {
            if (!usuarioRepository.existsByResidente_IdAndActivoTrueAndCorreoVerificadoTrueAndAvisosLlegadaTrue(
                    evento.residenteId())) {
                return;
            }
            notificacionService.enviarCorreo(evento.correoResidente(), evento.nombreResidente(),
                    "Llegó tu visita: " + evento.nombreVisitante(),
                    Correos.plantilla("Llegó tu visita", """
                            <p>Hola %s:</p>
                            <p><strong>%s</strong> acaba de entrar al condominio para visitarte en <strong>%s</strong>.</p>
                            <p><strong>Hora de entrada:</strong> %s<br>
                            <strong>Motivo:</strong> %s</p>
                            <p style="color:#5d6b7a;font-size:13px">Si no esperabas esta visita, comunícate con la caseta.
                            Puedes desactivar estos avisos en "Mi cuenta".</p>
                            """.formatted(
                            Correos.seguro(evento.nombreResidente()),
                            Correos.seguro(evento.nombreVisitante()),
                            Correos.seguro(evento.vivienda()),
                            Correos.seguro(FORMATO_HORA.format(evento.fechaEntrada())),
                            Correos.seguro(evento.motivo()))));
        } catch (RuntimeException e) {
            // En otro hilo nadie atraparía el error: se deja en el log y la entrada sigue registrada
            log.error("No se pudo avisar la llegada al residente {}: {}", evento.residenteId(), e.getMessage());
        }
    }
}
