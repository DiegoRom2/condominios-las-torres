package mx.unam.aragon.tsp.lastorres.condominios.businessLayer;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.EntradaRegistradaEvento;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.IdDto;
import mx.unam.aragon.tsp.lastorres.condominios.entities.AccesoEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.VisitanteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.NoEncontradoException;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Mappers;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IAccesoRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IPaseRepository;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Resultado;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tabla;

/**
 * Bitácora de la caseta: entradas y salidas de visitantes.
 * Es el corazón del control de acceso.
 */
@Service
public class AccesosBusinessLayer {

    /** Hora de la CDMX aunque el servidor en la nube esté en otra zona. */
    private static final ZoneId ZONA_HORARIA = ZoneId.of("America/Mexico_City");

    private final IAccesoRepository accesoRepository;
    private final VisitantesBusinessLayer visitantesBusinessLayer;
    private final ViviendasBusinessLayer viviendasBusinessLayer;
    private final ApplicationEventPublisher eventos;
    private final IPaseRepository paseRepository;

    public AccesosBusinessLayer(IAccesoRepository accesoRepository, VisitantesBusinessLayer visitantesBusinessLayer,
            ViviendasBusinessLayer viviendasBusinessLayer, ApplicationEventPublisher eventos,
            IPaseRepository paseRepository) {
        this.accesoRepository = accesoRepository;
        this.visitantesBusinessLayer = visitantesBusinessLayer;
        this.viviendasBusinessLayer = viviendasBusinessLayer;
        this.eventos = eventos;
        this.paseRepository = paseRepository;
    }

    /**
     * Bitácora con el orden y los filtros que eligió la persona (también se usa al exportar).
     * Columnas: visitante, torre, numero (+ piso), motivo (solo orden), entrada y salida (por día, y por
     * rango de horas con entradaDesde/entradaHasta y salidaDesde/salidaHasta), estado (Dentro o Salió).
     * Sin orden elegido, queda del acceso más reciente al más antiguo.
     *
     * @param soloDentro true = solo los visitantes que siguen dentro ("Dentro del condominio" en la caseta)
     */
    @Transactional(readOnly = true)
    public Resultado<AccesoDto> buscar(Consulta consulta, boolean soloDentro) {
        return tabla(true).aplicar(soloDentro ? obtenerDentro() : obtenerTodos(), consulta);
    }

    /** "Historial de visitas" del residente: mismas columnas, sin vivienda (siempre es la suya). */
    @Transactional(readOnly = true)
    public Resultado<AccesoDto> buscarDeResidente(int residenteId, Consulta consulta) {
        return tabla(false).aplicar(obtenerDeResidente(residenteId), consulta);
    }

    /** Opciones del filtro de la columna Estado. */
    public static final List<String> ESTADOS = List.of("Dentro", "Salió");

    private Tabla<AccesoDto> tabla(boolean conVivienda) {
        Tabla<AccesoDto> tabla = new Tabla<AccesoDto>()
                .texto("visitante", "Visitante", AccesoDto::getVisitante);
        if (conVivienda) {
            tabla.torre("torre", AccesoDto::getTorre, viviendasBusinessLayer::existeTorre)
                    .numeroInterior("numero", AccesoDto::getNumero, viviendasBusinessLayer::existeNumero)
                    .piso("piso", AccesoDto::getPiso, viviendasBusinessLayer::existePiso);
        }
        return tabla.soloOrden("motivo", "Motivo", AccesoDto::getMotivo)
                .fecha("entrada", "Entrada", AccesoDto::getFechaEntrada)
                .conHoras("entrada", "Hora de entrada", AccesoDto::getFechaEntrada)
                .fecha("salida", "Salida", AccesoDto::getFechaSalida)
                .conHoras("salida", "Hora de salida", AccesoDto::getFechaSalida)
                .lista("estado", "Estado", a -> a.isDentro() ? "Dentro" : "Salió", ESTADOS);
    }

    /**
     * Todos los accesos, del más reciente al más antiguo. Cada uno dice si su salida se puede anular:
     * solo la del acceso más reciente de cada visitante, y solo si el visitante sigue autorizado.
     */
    @Transactional(readOnly = true)
    public List<AccesoDto> obtenerTodos() {
        List<AccesoEntity> accesos = accesoRepository.findAllByOrderByFechaEntradaDescIdDesc();
        // La lista viene del más reciente al más antiguo: el primero que aparece de cada visitante es su último acceso
        Set<Integer> visitantesVistos = new HashSet<>();
        return accesos.stream()
                .map(a -> {
                    AccesoDto dto = Mappers.toDto(a);
                    boolean esElUltimo = visitantesVistos.add(a.getVisitante().getId());
                    dto.setAnulable(esElUltimo && a.getFechaSalida() != null && a.getVisitante().isActivo());
                    return dto;
                })
                .toList();
    }

    /** Visitantes que entraron y todavía no registran su salida. */
    public List<AccesoDto> obtenerDentro() {
        return accesoRepository.findByFechaSalidaIsNullOrderByFechaEntradaDesc().stream()
                .map(Mappers::toDto)
                .toList();
    }

    /** Accesos de los visitantes de un residente (pantalla "Mis visitas"). */
    public List<AccesoDto> obtenerDeResidente(int residenteId) {
        return accesoRepository.findByVisitante_Residente_IdOrderByFechaEntradaDesc(residenteId).stream()
                .map(Mappers::toDto)
                .toList();
    }

    public AccesoDto obtenerPorId(int id) {
        return Mappers.toDto(obtenerEntidad(id));
    }

    /**
     * Entrada autorizada a mano en la caseta (o por la API), sin escanear un QR.
     * Si la visita tenía un pase QR sin usar para hoy, ese pase queda como usado: ya entró, y un pase
     * sirve para una sola entrada (si no, al salir podría volver a entrar con él el mismo día).
     */
    @Transactional
    public IdDto registrarEntrada(AccesoDtoIn dtoIn) {
        IdDto acceso = registrarEntradaConPase(dtoIn);
        LocalDateTime ahora = LocalDateTime.now(ZONA_HORARIA);
        paseRepository.findByVisitante_IdAndFechaAndFechaUsoIsNullAndFechaCancelacionIsNullOrderByIdAsc(
                        dtoIn.getVisitanteId(), ahora.toLocalDate()).stream()
                .findFirst()
                .ifPresent(pase -> {
                    pase.setFechaUso(ahora);
                    paseRepository.save(pase);
                });
        return acceso;
    }

    /**
     * Registra la entrada sin tocar los pases. La usa PasesBusinessLayer cuando el guardia escanea el QR:
     * ahí el pase escaneado es el que se marca como usado.
     */
    @Transactional
    public IdDto registrarEntradaConPase(AccesoDtoIn dtoIn) {
        VisitanteEntity visitante = visitantesBusinessLayer.obtenerEntidad(dtoIn.getVisitanteId());
        String nombre = visitante.getNombreCompleto();

        if (accesoRepository.existsByVisitante_IdAndFechaSalidaIsNull(visitante.getId())) {
            throw new ReglaNegocioException(nombre + " ya está dentro del condominio");
        }

        AccesoEntity entity = accesoRepository.save(new AccesoEntity(
                visitante,
                nombre,
                visitante.getResidente().getVivienda(),
                dtoIn.getMotivo().trim(),
                LocalDateTime.now(ZONA_HORARIA)));

        // El aviso al residente sale hasta que la transacción se confirma, y en otro hilo
        // (ver AvisoLlegadaService): si algo falla aquí, no se manda nada.
        ResidenteEntity residente = visitante.getResidente();
        eventos.publishEvent(new EntradaRegistradaEvento(
                residente.getId(),
                residente.getCorreo(),
                residente.getNombre(),
                nombre,
                entity.getVivienda(),
                entity.getMotivo(),
                entity.getFechaEntrada()));

        return new IdDto(entity.getId(), "Entrada autorizada");
    }

    @Transactional
    public IdDto registrarSalida(int id) {
        AccesoEntity entity = obtenerEntidad(id);

        if (entity.getFechaSalida() != null) {
            throw new ReglaNegocioException("La salida de este acceso ya se había registrado");
        }

        entity.setFechaSalida(LocalDateTime.now(ZONA_HORARIA));
        accesoRepository.save(entity);

        return new IdDto(id, "Salida autorizada");
    }

    /**
     * Deshace una salida registrada por error: el visitante vuelve a aparecer dentro.
     * Reglas: solo la última salida de ese visitante (si ya volvió a entrar, no se puede, porque
     * quedaría "dentro" dos veces) y solo si el visitante sigue autorizado.
     */
    @Transactional
    public IdDto anularSalida(int id) {
        AccesoEntity entity = obtenerEntidad(id);
        VisitanteEntity visitante = entity.getVisitante();

        if (entity.getFechaSalida() == null) {
            throw new ReglaNegocioException("Este acceso no tiene salida registrada");
        }
        if (accesoRepository.existsByVisitante_IdAndFechaSalidaIsNull(visitante.getId())) {
            throw new ReglaNegocioException(entity.getNombreVisitante()
                    + " ya volvió a entrar; no se puede anular una salida anterior");
        }
        boolean esElUltimo = accesoRepository.findFirstByVisitante_IdOrderByFechaEntradaDescIdDesc(visitante.getId())
                .map(ultimo -> ultimo.getId().equals(entity.getId()))
                .orElse(false);
        if (!esElUltimo) {
            throw new ReglaNegocioException("Solo se puede anular la última salida de " + entity.getNombreVisitante());
        }
        if (!visitante.isActivo()) {
            throw new ReglaNegocioException(entity.getNombreVisitante() + " ya no está registrado");
        }

        entity.setFechaSalida(null);
        accesoRepository.save(entity);

        return new IdDto(id, "Salida anulada: " + entity.getNombreVisitante() + " vuelve a aparecer dentro");
    }

    private AccesoEntity obtenerEntidad(int id) {
        return accesoRepository.findById(id)
                .orElseThrow(() -> new NoEncontradoException("No existe el acceso con id " + id));
    }
}
