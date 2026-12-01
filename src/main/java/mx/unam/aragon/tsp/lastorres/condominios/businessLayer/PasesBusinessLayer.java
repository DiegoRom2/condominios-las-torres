package mx.unam.aragon.tsp.lastorres.condominios.businessLayer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.IdDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseCasetaDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseNuevoDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseRechazadoEvento;
import mx.unam.aragon.tsp.lastorres.condominios.entities.PaseEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.VisitanteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.NoEncontradoException;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Mappers;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tokens;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IPaseRepository;

/**
 * Pases de entrada con QR.
 *
 * 1. El residente genera un pase para uno de sus visitantes y un día (hoy o hasta 30 días después).
 * 2. El sistema le da un QR con un enlace a la caseta; el residente se lo manda a su visita.
 * 3. El guardia escanea el QR con su celular: ve quién es el visitante y, si el pase es válido,
 *    registra la entrada (el pase queda usado) o lo rechaza (si la persona no es la autorizada).
 *
 * Reglas:
 * - El pase sirve solo el día elegido y una sola vez.
 * - El residente puede cancelarlo mientras no se use.
 * - Si el residente quita la autorización del visitante, sus pases dejan de servir.
 * - Al usarlo, la entrada se registra con la misma lógica de la caseta: no puede entrar
 *   si ya está dentro, y al residente le llega el aviso de llegada.
 */
@Service
public class PasesBusinessLayer {

    private static final ZoneId ZONA_HORARIA = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter FORMATO_DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'a las' HH:mm");
    private static final int DIAS_MAXIMOS = 30;
    private static final String MOTIVO_PREDETERMINADO = "Visita con pase QR";

    private final IPaseRepository paseRepository;
    private final VisitantesBusinessLayer visitantesBusinessLayer;
    private final AccesosBusinessLayer accesosBusinessLayer;
    private final ApplicationEventPublisher eventos;
    private final String urlSistema;

    public PasesBusinessLayer(IPaseRepository paseRepository, VisitantesBusinessLayer visitantesBusinessLayer,
            AccesosBusinessLayer accesosBusinessLayer, ApplicationEventPublisher eventos,
            @Value("${app.url:http://localhost:8081}") String urlSistema) {
        this.paseRepository = paseRepository;
        this.visitantesBusinessLayer = visitantesBusinessLayer;
        this.accesosBusinessLayer = accesosBusinessLayer;
        this.eventos = eventos;
        this.urlSistema = urlSistema.endsWith("/") ? urlSistema.substring(0, urlSistema.length() - 1) : urlSistema;
    }

    // ---------------------------------------------------------------- Residente

    /** Crea un pase para un visitante del residente. Si no se indica día, es para hoy. */
    @Transactional
    public PaseNuevoDto crear(int visitanteId, int residenteId, LocalDate fecha) {
        VisitanteEntity visitante = visitantesBusinessLayer.obtenerEntidad(visitanteId);
        if (visitante.getResidente().getId() != residenteId) {
            // Igual que con los visitantes: si no es suyo, "no existe"
            throw new NoEncontradoException("No existe el visitante con id " + visitanteId);
        }
        LocalDate hoy = hoy();
        LocalDate dia = fecha == null ? hoy : fecha;
        if (dia.isBefore(hoy)) {
            throw new ReglaNegocioException("El pase no puede ser para un día que ya pasó");
        }
        if (dia.isAfter(hoy.plusDays(DIAS_MAXIMOS))) {
            throw new ReglaNegocioException("Solo puedes generar pases para los próximos " + DIAS_MAXIMOS + " días");
        }
        String codigo = Tokens.generar();
        PaseEntity entity = paseRepository.save(
                new PaseEntity(visitante, Tokens.hash(codigo), dia, LocalDateTime.now(ZONA_HORARIA)));
        return new PaseNuevoDto(entity.getId(), nombreCompleto(visitante), dia, codigo);
    }

    /** Pases de los visitantes de un residente (pantalla "Mis pases"). */
    @Transactional(readOnly = true)
    public List<PaseDto> obtenerDeResidente(int residenteId) {
        LocalDate hoy = hoy();
        return paseRepository.findByVisitante_Residente_IdOrderByFechaDescIdDesc(residenteId).stream()
                .map(p -> {
                    String estado = estado(p, hoy);
                    return new PaseDto(p.getId(), nombreCompleto(p.getVisitante()), p.getFecha(), estado,
                            descripcionParaResidente(p, estado), "VIGENTE".equals(estado) || "PROGRAMADO".equals(estado));
                })
                .toList();
    }

    /** El residente cancela uno de sus pases (por ejemplo, si la visita ya no va a llegar). */
    @Transactional
    public IdDto cancelar(int paseId, int residenteId) {
        PaseEntity entity = paseRepository.findByIdAndVisitante_Residente_Id(paseId, residenteId)
                .orElseThrow(() -> new NoEncontradoException("No existe el pase con id " + paseId));
        String estado = estado(entity, hoy());
        if (!"VIGENTE".equals(estado) && !"PROGRAMADO".equals(estado)) {
            throw new ReglaNegocioException("Este pase ya no se puede cancelar: " + descripcionParaResidente(entity, estado));
        }
        entity.setFechaCancelacion(LocalDateTime.now(ZONA_HORARIA));
        entity.setMotivoCancelacion("Lo cancelaste");
        paseRepository.save(entity);
        return new IdDto(paseId, "Pase cancelado");
    }

    /** La dirección que va dentro del QR: abre la pantalla del pase en la caseta. */
    public String enlaceCaseta(String codigo) {
        return urlSistema + "/caseta/pase?c=" + codigo;
    }

    // ---------------------------------------------------------------- Caseta

    /** Lo que ve el guardia al escanear el QR. Nunca lanza excepción: si el código no sirve, lo explica. */
    @Transactional(readOnly = true)
    public PaseCasetaDto consultar(String codigo) {
        return buscar(codigo, false)
                .map(p -> paraCaseta(p, estado(p, hoy())))
                .orElseGet(PaseCasetaDto::noExiste);
    }

    /**
     * Registra la entrada del visitante con su pase. Todo pasa en una sola transacción:
     * si la entrada no se puede registrar (por ejemplo, ya está dentro), el pase no se gasta.
     */
    @Transactional
    public IdDto registrarEntrada(String codigo, String motivo) {
        PaseEntity entity = buscar(codigo, true)
                .orElseThrow(() -> new ReglaNegocioException(PaseCasetaDto.noExiste().mensaje()));
        String estado = estado(entity, hoy());
        if (!"VIGENTE".equals(estado)) {
            throw new ReglaNegocioException(mensajeParaCaseta(entity, estado));
        }
        String motivoLimpio = motivo == null || motivo.isBlank() ? MOTIVO_PREDETERMINADO : motivo.trim();
        if (motivoLimpio.length() > 120) {
            throw new ReglaNegocioException("El motivo no puede tener más de 120 caracteres");
        }
        // La misma lógica de la caseta: revisa que no esté dentro y avisa al residente
        IdDto acceso = accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(entity.getVisitante().getId(), motivoLimpio));
        entity.setFechaUso(LocalDateTime.now(ZONA_HORARIA));
        paseRepository.save(entity);
        return new IdDto(acceso.getId(), "Entrada registrada con pase: " + nombreCompleto(entity.getVisitante()));
    }

    /**
     * El guardia rechaza el pase, por ejemplo si la persona que lo trae no es la autorizada.
     * El pase se cancela y al residente le llega un correo.
     */
    @Transactional
    public IdDto rechazar(String codigo, String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new ReglaNegocioException("Escribe por qué se rechaza el pase");
        }
        String motivoLimpio = motivo.trim();
        if (motivoLimpio.length() > 150) {
            throw new ReglaNegocioException("El motivo no puede tener más de 150 caracteres");
        }
        PaseEntity entity = buscar(codigo, true)
                .orElseThrow(() -> new ReglaNegocioException(PaseCasetaDto.noExiste().mensaje()));
        String estado = estado(entity, hoy());
        if (!"VIGENTE".equals(estado) && !"PROGRAMADO".equals(estado)) {
            throw new ReglaNegocioException(mensajeParaCaseta(entity, estado));
        }
        LocalDateTime ahora = LocalDateTime.now(ZONA_HORARIA);
        entity.setFechaCancelacion(ahora);
        entity.setMotivoCancelacion("Rechazado en la caseta: " + motivoLimpio);
        paseRepository.save(entity);

        // El correo sale hasta que se confirma la transacción (ver AvisoPaseService)
        ResidenteEntity residente = entity.getVisitante().getResidente();
        eventos.publishEvent(new PaseRechazadoEvento(residente.getId(), residente.getCorreo(), residente.getNombre(),
                nombreCompleto(entity.getVisitante()), entity.getFecha(), motivoLimpio, ahora));
        return new IdDto(entity.getId(), "Pase rechazado; se le avisó al residente");
    }

    // ---------------------------------------------------------------- Apoyo

    private Optional<PaseEntity> buscar(String codigo, boolean bloquear) {
        // Los códigos que generamos miden 43 caracteres; cualquier otra cosa ni se busca
        if (codigo == null || codigo.isBlank() || codigo.length() > 100) {
            return Optional.empty();
        }
        String hash = Tokens.hash(codigo.trim());
        return bloquear ? paseRepository.findConBloqueoByCodigoHash(hash) : paseRepository.findByCodigoHash(hash);
    }

    /** VIGENTE, PROGRAMADO, USADO, CANCELADO, CADUCADO o SIN_AUTORIZACION. */
    private String estado(PaseEntity p, LocalDate hoy) {
        if (p.getFechaUso() != null) {
            return "USADO";
        }
        if (p.getFechaCancelacion() != null) {
            return "CANCELADO";
        }
        if (!p.getVisitante().isActivo() || !p.getVisitante().getResidente().isActivo()) {
            return "SIN_AUTORIZACION";
        }
        if (p.getFecha().isBefore(hoy)) {
            return "CADUCADO";
        }
        if (p.getFecha().isAfter(hoy)) {
            return "PROGRAMADO";
        }
        return "VIGENTE";
    }

    private String descripcionParaResidente(PaseEntity p, String estado) {
        return switch (estado) {
            case "VIGENTE" -> "Válido hoy";
            case "PROGRAMADO" -> "Válido el " + FORMATO_DIA.format(p.getFecha());
            case "USADO" -> "Usado el " + FORMATO_HORA.format(p.getFechaUso());
            case "CANCELADO" -> p.getMotivoCancelacion();
            case "CADUCADO" -> "Caducó sin usarse";
            default -> "Ya no autorizas a este visitante";
        };
    }

    private String mensajeParaCaseta(PaseEntity p, String estado) {
        return switch (estado) {
            case "VIGENTE" -> "Pase válido para hoy. Pide una identificación y revisa que el nombre coincida.";
            case "PROGRAMADO" -> "Este pase es para el " + FORMATO_DIA.format(p.getFecha()) + "; hoy todavía no es válido.";
            case "USADO" -> "Este pase ya se usó el " + FORMATO_HORA.format(p.getFechaUso()) + ". Cada pase sirve una sola vez.";
            case "CANCELADO" -> p.getMotivoCancelacion().startsWith("Rechazado")
                    ? "Este pase ya se había rechazado en la caseta."
                    : "El residente canceló este pase.";
            case "CADUCADO" -> "Este pase era para el " + FORMATO_DIA.format(p.getFecha()) + " y ya caducó.";
            default -> "El residente ya no autoriza a este visitante.";
        };
    }

    private PaseCasetaDto paraCaseta(PaseEntity p, String estado) {
        VisitanteEntity v = p.getVisitante();
        ResidenteEntity r = v.getResidente();
        return new PaseCasetaDto("VIGENTE".equals(estado), estado, mensajeParaCaseta(p, estado), nombreCompleto(v),
                v.getPlacas(), r.getNombre() + " " + r.getApellidos(), Mappers.etiqueta(r.getVivienda()), p.getFecha());
    }

    private static String nombreCompleto(VisitanteEntity v) {
        return v.getNombre() + " " + v.getApellidos();
    }

    private static LocalDate hoy() {
        return LocalDate.now(ZONA_HORARIA);
    }
}
