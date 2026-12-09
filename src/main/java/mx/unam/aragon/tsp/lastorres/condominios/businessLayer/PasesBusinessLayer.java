package mx.unam.aragon.tsp.lastorres.condominios.businessLayer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.Set;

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
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseVisitanteDto;
import mx.unam.aragon.tsp.lastorres.condominios.entities.PaseEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.VisitanteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.NoEncontradoException;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.CodigosQr;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.CodigosTemporales;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Mappers;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Resultado;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tabla;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tokens;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IPaseRepository;

/**
 * Pases de entrada con QR dinámico.
 *
 * 1. El residente genera un pase para uno de sus visitantes y un día (hoy o hasta 30 días después),
 *    y le manda a su visita el enlace /pase/CODIGO.
 * 2. La visita abre el enlace: el pase se queda ligado a ese celular (una cookie) y ahí aparece un QR
 *    que cambia cada 30 segundos. El QR trae /caseta/pase?p=ID&t=CODIGO_TEMPORAL.
 * 3. El guardia escanea el QR con su celular: ve quién es la visita y, si el pase es válido,
 *    registra la entrada (el pase queda usado) o lo rechaza (si la persona no es la autorizada).
 *
 * Así, una captura de pantalla del QR deja de servir en menos de un minuto, y si alguien reenvía el
 * enlace, en otro celular no se abre.
 *
 * Reglas:
 * - El pase sirve solo el día elegido y una sola vez.
 * - El residente puede cancelarlo mientras no se use, o "liberarlo" para que se abra en otro celular.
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

    /** Al escanear: se acepta el QR actual y el anterior (hasta 1 minuto con intervalos de 30 s). */
    private static final int INTERVALOS_AL_ESCANEAR = 1;
    /** Al registrar: el guardia tiene hasta 10 minutos para revisar la identificación y decidir. */
    private static final int INTERVALOS_AL_DECIDIR = 20;

    private static final String QR_VENCIDO = "Este QR ya cambió o es una captura de pantalla. Pide a la visita que "
            + "abra su pase en su dispositivo y vuelve a escanear el QR que aparece en ese momento.";

    private final IPaseRepository paseRepository;
    private final VisitantesBusinessLayer visitantesBusinessLayer;
    private final AccesosBusinessLayer accesosBusinessLayer;
    private final CodigosTemporales codigosTemporales;
    private final ApplicationEventPublisher eventos;
    private final String urlSistema;

    public PasesBusinessLayer(IPaseRepository paseRepository, VisitantesBusinessLayer visitantesBusinessLayer,
            AccesosBusinessLayer accesosBusinessLayer, CodigosTemporales codigosTemporales,
            ApplicationEventPublisher eventos, @Value("${app.url:http://localhost:8081}") String urlSistema) {
        this.paseRepository = paseRepository;
        this.visitantesBusinessLayer = visitantesBusinessLayer;
        this.accesosBusinessLayer = accesosBusinessLayer;
        this.codigosTemporales = codigosTemporales;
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
        // Un pase a la vez: mientras el de ese día no se use, no se genera otro
        if (!paseRepository.findByVisitante_IdAndFechaAndFechaUsoIsNullAndFechaCancelacionIsNullOrderByIdAsc(
                visitanteId, dia).isEmpty()) {
            throw new ReglaNegocioException(nombreCompleto(visitante) + " ya tiene un pase QR para el "
                    + FORMATO_DIA.format(dia) + " que todavía no se usa. Úsalo, o cancélalo en Mis pases QR "
                    + "si necesitas uno nuevo.");
        }
        String codigo = Tokens.generar();
        PaseEntity entity = paseRepository.save(
                new PaseEntity(visitante, Tokens.hash(codigo), dia, LocalDateTime.now(ZONA_HORARIA)));
        return new PaseNuevoDto(entity.getId(), nombreCompleto(visitante), dia, codigo);
    }

    /** Ids de los visitantes con un pase QR sin usar para hoy: la caseta avisa al elegirlos. */
    @Transactional(readOnly = true)
    public Set<Integer> visitantesConPaseHoy() {
        return paseRepository.idsVisitantesConPaseSinUsar(hoy());
    }

    /** Pases de los visitantes de un residente (pantalla "Mis pases"). */
    @Transactional(readOnly = true)
    public List<PaseDto> obtenerDeResidente(int residenteId) {
        LocalDate hoy = hoy();
        return paseRepository.findByVisitante_Residente_IdOrderByFechaDescIdDesc(residenteId).stream()
                .map(p -> paraResidente(p, hoy))
                .toList();
    }

    /**
     * "Mis pases QR" con el orden y los filtros que eligió el residente.
     * Columnas: visitante, dia (acepta días que no llegan), estado, motivo, enlace.
     */
    @Transactional(readOnly = true)
    public Resultado<PaseDto> buscarDeResidente(int residenteId, Consulta consulta) {
        return new Tabla<PaseDto>()
                .texto("visitante", "Visitante", PaseDto::visitante)
                .fechaFutura("dia", "Día", p -> p.fecha().atStartOfDay())
                .lista("estado", "Estado", PaseDto::estado, PaseDto.ESTADOS)
                .texto("motivo", "Motivo", PaseDto::motivo)
                .lista("enlace", "Enlace", PaseDto::enlace, PaseDto.ENLACES)
                .aplicar(obtenerDeResidente(residenteId), consulta);
    }

    /** Página de un pase ("Ver"): solo si es de un visitante de este residente; si no, 404. */
    @Transactional(readOnly = true)
    public PaseDto obtenerPropio(int paseId, int residenteId) {
        return paraResidente(propio(paseId, residenteId), hoy());
    }

    /** El residente cancela uno de sus pases (por ejemplo, si la visita ya no va a llegar). */
    @Transactional
    public IdDto cancelar(int paseId, int residenteId) {
        PaseEntity entity = propio(paseId, residenteId);
        String estado = estado(entity, hoy());
        if (!sigueActivo(estado)) {
            throw new ReglaNegocioException("Este pase ya no se puede cancelar: " + descripcionParaResidente(entity, estado));
        }
        entity.setFechaCancelacion(LocalDateTime.now(ZONA_HORARIA));
        entity.setMotivoCancelacion("Lo cancelaste");
        entity.setCanceladoPor(RESIDENTE);
        paseRepository.save(entity);
        return new IdDto(paseId, "Pase cancelado");
    }

    /**
     * Desliga el pase del celular donde se abrió, para que se pueda abrir en otro
     * (por ejemplo, si la visita cambió de celular o si el residente abrió el enlace por error).
     */
    @Transactional
    public IdDto liberarCelular(int paseId, int residenteId) {
        PaseEntity entity = propio(paseId, residenteId);
        if (!sigueActivo(estado(entity, hoy()))) {
            throw new ReglaNegocioException("Este pase ya no está activo");
        }
        entity.setDispositivoHash(null);
        paseRepository.save(entity);
        return new IdDto(paseId, "Listo: el pase QR se puede abrir de nuevo, en el primer dispositivo que lo abra");
    }

    /** El enlace que el residente le manda a su visita. */
    public String enlaceVisitante(String codigo) {
        return urlSistema + "/pase/" + codigo;
    }

    // ---------------------------------------------------------------- Visita

    /**
     * Lo que ve la visita al abrir su enlace. Nunca lanza excepción: si algo no sirve, lo explica.
     *
     * @param dispositivo valor de la cookie de este celular (null si no tiene)
     */
    @Transactional(readOnly = true)
    public PaseVisitanteDto paraVisitante(String codigo, String dispositivo) {
        Optional<PaseEntity> pase = porCodigo(codigo, false);
        if (pase.isEmpty()) {
            return PaseVisitanteDto.noExiste();
        }
        PaseEntity p = pase.get();
        String estado = estado(p, hoy());
        if (sigueActivo(estado)) {
            if (p.getDispositivoHash() == null) {
                return paraVisitante(p, "SIN_ABRIR", "Tu pase todavía no está abierto en ningún dispositivo.", false);
            }
            if (dispositivo == null || !Tokens.hash(dispositivo).equals(p.getDispositivoHash())) {
                return paraVisitante(p, "OTRO_CELULAR", "Este pase ya se abrió en otro dispositivo o navegador. Ábrelo donde "
                        + "lo abriste la primera vez, o pide a quien te invitó que lo libere o te mande uno nuevo.", false);
            }
        }
        return paraVisitante(p, estado, mensajeParaVisitante(p, estado), "VIGENTE".equals(estado));
    }

    /** La visita abre su pase: se queda ligado a este celular. */
    @Transactional
    public void abrir(String codigo, String dispositivo) {
        PaseEntity entity = porCodigo(codigo, true)
                .orElseThrow(() -> new ReglaNegocioException(PaseVisitanteDto.noExiste().mensaje()));
        String estado = estado(entity, hoy());
        if (!sigueActivo(estado)) {
            throw new ReglaNegocioException(mensajeParaVisitante(entity, estado));
        }
        String hash = Tokens.hash(dispositivo);
        if (entity.getDispositivoHash() == null) {
            entity.setDispositivoHash(hash);
            paseRepository.save(entity);
        } else if (!entity.getDispositivoHash().equals(hash)) {
            throw new ReglaNegocioException("Este pase ya se abrió en otro dispositivo o navegador.");
        }
    }

    // ---------------------------------------------------------------- Caseta

    /** Lo que ve el guardia al escanear el QR. Nunca lanza excepción: si el QR no sirve, lo explica. */
    @Transactional(readOnly = true)
    public PaseCasetaDto consultar(Integer paseId, String codigoTemporal) {
        Optional<PaseEntity> pase = paseId == null ? Optional.empty() : paseRepository.findById(paseId);
        if (pase.isEmpty()) {
            return PaseCasetaDto.noExiste();
        }
        PaseEntity p = pase.get();
        if (!codigosTemporales.esValido(p.getId(), codigoTemporal, INTERVALOS_AL_ESCANEAR)) {
            return paraCaseta(p, "QR_VENCIDO", QR_VENCIDO);
        }
        String estado = estado(p, hoy());
        return paraCaseta(p, estado, mensajeParaCaseta(p, estado));
    }

    /**
     * Registra la entrada de la visita con su pase. Todo pasa en una sola transacción:
     * si la entrada no se puede registrar (por ejemplo, ya está dentro), el pase no se gasta.
     */
    @Transactional
    public IdDto registrarEntrada(Integer paseId, String codigoTemporal, String motivo) {
        PaseEntity entity = paraDecidir(paseId, codigoTemporal);
        String estado = estado(entity, hoy());
        if (!"VIGENTE".equals(estado)) {
            throw new ReglaNegocioException(mensajeParaCaseta(entity, estado));
        }
        String motivoLimpio = motivo == null || motivo.isBlank() ? MOTIVO_PREDETERMINADO : motivo.trim();
        if (motivoLimpio.length() > 120) {
            throw new ReglaNegocioException("El motivo no puede tener más de 120 caracteres");
        }
        // La misma lógica de la caseta: revisa que no esté dentro y avisa al residente
        IdDto acceso = accesosBusinessLayer.registrarEntradaConPase(new AccesoDtoIn(entity.getVisitante().getId(), motivoLimpio));
        entity.setFechaUso(LocalDateTime.now(ZONA_HORARIA));
        paseRepository.save(entity);
        return new IdDto(acceso.getId(), "Entrada autorizada con pase: " + nombreCompleto(entity.getVisitante()));
    }

    /**
     * El guardia (o el administrador, que también cubre la caseta) rechaza el pase, por ejemplo si la
     * persona que lo trae no es la autorizada. El pase se cancela y al residente le llega un correo.
     *
     * @param rechazadoPor GUARDIA o ADMIN, para que el residente vea quién lo rechazó
     */
    @Transactional
    public IdDto rechazar(Integer paseId, String codigoTemporal, String motivo, String rechazadoPor) {
        if (motivo == null || motivo.isBlank()) {
            throw new ReglaNegocioException("Escribe por qué se rechaza el pase");
        }
        String motivoLimpio = motivo.trim();
        if (motivoLimpio.length() > 150) {
            throw new ReglaNegocioException("El motivo no puede tener más de 150 caracteres");
        }
        PaseEntity entity = paraDecidir(paseId, codigoTemporal);
        String estado = estado(entity, hoy());
        if (!sigueActivo(estado)) {
            throw new ReglaNegocioException(mensajeParaCaseta(entity, estado));
        }
        LocalDateTime ahora = LocalDateTime.now(ZONA_HORARIA);
        entity.setFechaCancelacion(ahora);
        entity.setMotivoCancelacion(RECHAZO + motivoLimpio);
        entity.setCanceladoPor(ADMIN.equals(rechazadoPor) ? ADMIN : GUARDIA);
        paseRepository.save(entity);

        // El correo sale hasta que se confirma la transacción (ver AvisoPaseService)
        ResidenteEntity residente = entity.getVisitante().getResidente();
        eventos.publishEvent(new PaseRechazadoEvento(residente.getId(), residente.getCorreo(), residente.getNombre(),
                nombreCompleto(entity.getVisitante()), entity.getFecha(), motivoLimpio, ahora));
        return new IdDto(entity.getId(), "Pase rechazado; se le avisó al residente");
    }

    // ---------------------------------------------------------------- Apoyo

    /** Quién canceló o rechazó un pase (columna cancelado_por). */
    public static final String RESIDENTE = "RESIDENTE";
    public static final String GUARDIA = "GUARDIA";
    public static final String ADMIN = "ADMIN";

    /** Así empieza el motivo de un pase rechazado en la caseta; lo que sigue es lo que escribió quien lo rechazó. */
    private static final String RECHAZO = "Rechazado en la caseta: ";

    private PaseDto paraResidente(PaseEntity p, LocalDate hoy) {
        String estado = estado(p, hoy);
        boolean rechazado = "CANCELADO".equals(estado) && p.getMotivoCancelacion() != null
                && p.getMotivoCancelacion().startsWith(RECHAZO);
        String estadoTexto = switch (estado) {
            case "VIGENTE" -> "Vigente";
            case "PROGRAMADO" -> "Programado";
            case "USADO" -> "Usado";
            case "CADUCADO" -> "Vencido";
            default -> rechazado ? "Rechazado" : "Cancelado"; // CANCELADO o SIN_AUTORIZACION
        };
        String motivo = null;
        String quien = null;
        if (rechazado) {
            motivo = p.getMotivoCancelacion().substring(RECHAZO.length());
            quien = ADMIN.equals(p.getCanceladoPor()) ? "Admin" : "Guardia";
        } else if ("CANCELADO".equals(estado)) {
            motivo = "Lo cancelaste tú";
            quien = "Tú";
        } else if ("SIN_AUTORIZACION".equals(estado)) {
            motivo = "Quitaste a este visitante de tu lista";
            quien = "Tú";
        }
        return new PaseDto(p.getId(), nombreCompleto(p.getVisitante()), p.getFecha(), estadoTexto,
                descripcionParaResidente(p, estado), motivo, quien, p.getFechaCreacion(), p.getFechaUso(),
                p.getFechaCancelacion(), sigueActivo(estado), p.getDispositivoHash() != null);
    }

    private PaseEntity propio(int paseId, int residenteId) {
        return paseRepository.findByIdAndVisitante_Residente_Id(paseId, residenteId)
                .orElseThrow(() -> new NoEncontradoException("No existe el pase con id " + paseId));
    }

    private Optional<PaseEntity> porCodigo(String codigo, boolean bloquear) {
        // Los códigos que generamos miden 43 caracteres; cualquier otra cosa ni se busca
        if (codigo == null || codigo.isBlank() || codigo.length() > 100) {
            return Optional.empty();
        }
        String hash = Tokens.hash(codigo.trim());
        return bloquear ? paseRepository.findConBloqueoByCodigoHash(hash) : paseRepository.findByCodigoHash(hash);
    }

    /** El pase que el guardia escaneó, bloqueado para que dos guardias no lo usen al mismo tiempo. */
    private PaseEntity paraDecidir(Integer paseId, String codigoTemporal) {
        PaseEntity entity = (paseId == null ? Optional.<PaseEntity>empty() : paseRepository.findConBloqueoById(paseId))
                .orElseThrow(() -> new ReglaNegocioException(PaseCasetaDto.noExiste().mensaje()));
        if (!codigosTemporales.esValido(entity.getId(), codigoTemporal, INTERVALOS_AL_DECIDIR)) {
            throw new ReglaNegocioException(QR_VENCIDO);
        }
        return entity;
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

    /** Un pase de hoy o de un día próximo, que no se ha usado ni cancelado. */
    private static boolean sigueActivo(String estado) {
        return "VIGENTE".equals(estado) || "PROGRAMADO".equals(estado);
    }

    private String descripcionParaResidente(PaseEntity p, String estado) {
        return switch (estado) {
            case "VIGENTE" -> "Válido hoy";
            case "PROGRAMADO" -> "Válido el " + FORMATO_DIA.format(p.getFecha());
            case "USADO" -> "Usado el " + FORMATO_HORA.format(p.getFechaUso());
            case "CANCELADO" -> (p.getMotivoCancelacion().startsWith(RECHAZO) ? "Rechazado en la caseta el " : "Cancelado el ")
                    + FORMATO_HORA.format(p.getFechaCancelacion());
            case "CADUCADO" -> "Caducó sin usarse";
            default -> "Ya quitaste a este visitante de tu lista";
        };
    }

    private String mensajeParaVisitante(PaseEntity p, String estado) {
        return switch (estado) {
            case "VIGENTE" -> "Enseña este QR en la caseta junto con una identificación.";
            case "PROGRAMADO" -> "Tu pase es para el " + FORMATO_DIA.format(p.getFecha()) + ". Ese día aparecerá aquí el QR.";
            case "USADO" -> "Ya entraste con este pase el " + FORMATO_HORA.format(p.getFechaUso()) + ". ¡Bienvenido!";
            case "CANCELADO" -> "Este pase se canceló. Pide a quien te invitó que te mande uno nuevo.";
            case "CADUCADO" -> "Este pase era para el " + FORMATO_DIA.format(p.getFecha()) + " y ya caducó.";
            default -> "Este pase ya no es válido.";
        };
    }

    private String mensajeParaCaseta(PaseEntity p, String estado) {
        return switch (estado) {
            case "VIGENTE" -> "Pase válido para hoy. Pide una identificación y revisa que el nombre coincida.";
            case "PROGRAMADO" -> "Este pase es para el " + FORMATO_DIA.format(p.getFecha()) + "; hoy todavía no es válido.";
            case "USADO" -> "Este pase ya se usó el " + FORMATO_HORA.format(p.getFechaUso()) + ". Cada pase sirve una sola vez.";
            case "CANCELADO" -> p.getMotivoCancelacion().startsWith(RECHAZO)
                    ? "Este pase ya se había rechazado en la caseta."
                    : "El residente canceló este pase.";
            case "CADUCADO" -> "Este pase era para el " + FORMATO_DIA.format(p.getFecha()) + " y ya caducó.";
            default -> "El residente ya no tiene registrado a este visitante.";
        };
    }

    private PaseVisitanteDto paraVisitante(PaseEntity p, String estado, String mensaje, boolean conQr) {
        String qr = null;
        int segundos = 0;
        if (conQr) {
            // El QR lleva el id del pase y el código de este intervalo; cambia cada 30 segundos
            qr = CodigosQr.dataUrl(urlSistema + "/caseta/pase?p=" + p.getId() + "&t="
                    + codigosTemporales.codigoActual(p.getId()));
            segundos = codigosTemporales.segundosRestantes();
        }
        return new PaseVisitanteDto(estado, mensaje, nombreCompleto(p.getVisitante()),
                Mappers.etiqueta(p.getVisitante().getResidente().getVivienda()), p.getFecha(), qr, segundos);
    }

    private PaseCasetaDto paraCaseta(PaseEntity p, String estado, String mensaje) {
        VisitanteEntity v = p.getVisitante();
        ResidenteEntity r = v.getResidente();
        return new PaseCasetaDto("VIGENTE".equals(estado), estado, mensaje, nombreCompleto(v),
                v.getPlacas(), r.getNombreCompleto(), Mappers.etiqueta(r.getVivienda()), p.getFecha());
    }

    private static String nombreCompleto(VisitanteEntity v) {
        return v.getNombreCompleto();
    }

    private static LocalDate hoy() {
        return LocalDate.now(ZONA_HORARIA);
    }
}
