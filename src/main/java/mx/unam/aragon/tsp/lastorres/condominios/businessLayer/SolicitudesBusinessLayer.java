package mx.unam.aragon.tsp.lastorres.condominios.businessLayer;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.ArchivoDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.IdDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.RegistroDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.SolicitudDto;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ArchivoEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.SolicitudRegistroEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.UsuarioEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ViviendaEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.NoEncontradoException;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Archivos;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Correos;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Mappers;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Resultado;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tabla;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IArchivoRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IResidenteRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.ISolicitudRegistroRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Nombres;

/**
 * Registro de residentes con aprobación:
 *  1. La persona llena el formulario público y sube su comprobante de domicilio (queda PENDIENTE).
 *  2. La administración revisa el comprobante y aprueba o rechaza.
 *  3. Al aprobar se crea su cuenta con rol RESIDENTE, todavía sin activar, y se le manda por correo
 *     un enlace de activación (ver ActivacionesBusinessLayer). Al rechazar, se le avisa el motivo.
 *  4. La cuenta solo sirve después de abrir el enlace: así se comprueba que el correo es suyo.
 */
@Service
public class SolicitudesBusinessLayer {

    private static final ZoneId ZONA_HORARIA = ZoneId.of("America/Mexico_City");

    private final ISolicitudRegistroRepository solicitudRepository;
    private final IArchivoRepository archivoRepository;
    private final IUsuarioRepository usuarioRepository;
    private final IResidenteRepository residenteRepository;
    private final ViviendasBusinessLayer viviendasBusinessLayer;
    private final PasswordEncoder passwordEncoder;
    private final INotificacionService notificacionService;
    private final ActivacionesBusinessLayer activacionesBusinessLayer;
    private final String urlSistema;

    public SolicitudesBusinessLayer(ISolicitudRegistroRepository solicitudRepository,
            IArchivoRepository archivoRepository,
            IUsuarioRepository usuarioRepository,
            IResidenteRepository residenteRepository,
            ViviendasBusinessLayer viviendasBusinessLayer,
            PasswordEncoder passwordEncoder,
            INotificacionService notificacionService,
            ActivacionesBusinessLayer activacionesBusinessLayer,
            @Value("${app.url:http://localhost:8081}") String urlSistema) {
        this.solicitudRepository = solicitudRepository;
        this.archivoRepository = archivoRepository;
        this.usuarioRepository = usuarioRepository;
        this.residenteRepository = residenteRepository;
        this.viviendasBusinessLayer = viviendasBusinessLayer;
        this.passwordEncoder = passwordEncoder;
        this.notificacionService = notificacionService;
        this.activacionesBusinessLayer = activacionesBusinessLayer;
        this.urlSistema = urlSistema.endsWith("/") ? urlSistema.substring(0, urlSistema.length() - 1) : urlSistema;
    }

    // ------------------------------------------------------------------
    // 1. Registro (formulario público)
    // ------------------------------------------------------------------

    @Transactional
    public IdDto registrar(RegistroDtoIn dtoIn, String nombreArchivo, byte[] datosArchivo) {
        if (!dtoIn.getContrasena().equals(dtoIn.getConfirmarContrasena())) {
            throw new ReglaNegocioException("Las contraseñas no coinciden");
        }
        ViviendaEntity vivienda = viviendasBusinessLayer.obtenerEntidad(dtoIn.getViviendaId());
        String usuario = dtoIn.getUsuario().trim().toLowerCase();
        String correo = dtoIn.getCorreo().trim().toLowerCase();

        if (usuarioRepository.existsByUsuarioIgnoreCase(usuario)
                || solicitudRepository.existsByUsuarioIgnoreCaseAndEstado(usuario, SolicitudRegistroEntity.PENDIENTE)) {
            throw new ReglaNegocioException("El usuario '" + usuario + "' ya está ocupado; elige otro");
        }
        if (solicitudRepository.existsByCorreoIgnoreCaseAndEstado(correo, SolicitudRegistroEntity.PENDIENTE)) {
            throw new ReglaNegocioException("Ya hay una solicitud en revisión con ese correo");
        }
        ResidenteEntity yaRegistrado = residenteRepository.findFirstByCorreoIgnoreCaseAndActivoTrue(correo).orElse(null);
        if (yaRegistrado != null && usuarioRepository.existsByResidente_IdAndActivoTrue(yaRegistrado.getId())) {
            throw new ReglaNegocioException("Ya existe una cuenta para ese correo; inicia sesión con ella");
        }
        // Máximo de residentes por vivienda: se avisa desde la solicitud, sin esperar a que la revisen.
        // Si la administración ya lo había registrado en esa vivienda, ya cuenta y no ocupa otro lugar.
        boolean yaViveAhi = yaRegistrado != null && yaRegistrado.getVivienda().getId().equals(vivienda.getId());
        if (!yaViveAhi && !viviendasBusinessLayer.tieneCupo(vivienda.getId(), 0)) {
            throw new ReglaNegocioException("La vivienda " + Mappers.etiqueta(vivienda) + " ya tiene el máximo de "
                    + viviendasBusinessLayer.getMaximoResidentes()
                    + " residentes. Si crees que es un error, comunícate con la administración.");
        }

        String tipo = validarComprobante(datosArchivo);
        ArchivoEntity archivo = archivoRepository.save(new ArchivoEntity(
                Archivos.limpiarNombre(nombreArchivo, tipo), tipo, datosArchivo, ahora()));

        SolicitudRegistroEntity solicitud = new SolicitudRegistroEntity();
        solicitud.setNombre(dtoIn.getNombre().trim());
        solicitud.setApellidoPaterno(dtoIn.getApellidoPaterno().trim());
        solicitud.setApellidoMaterno(Nombres.limpio(dtoIn.getApellidoMaterno()));
        solicitud.setCorreo(correo);
        solicitud.setTelefono(dtoIn.getTelefono());
        solicitud.setVivienda(vivienda);
        solicitud.setUsuario(usuario);
        solicitud.setContrasena(passwordEncoder.encode(dtoIn.getContrasena()));
        solicitud.setComprobanteId(archivo.getId());
        solicitud.setComprobanteNombre(archivo.getNombre());
        solicitud.setFechaSolicitud(ahora());
        solicitud = solicitudRepository.save(solicitud);

        // No se manda correo aquí a propósito: el formulario es público, y si mandara correos
        // cualquiera podría usarlo para enviar mensajes a direcciones ajenas.
        return new IdDto(solicitud.getId(), "Solicitud enviada");
    }

    /** Revisa que el comprobante exista, pese 2 MB o menos y sea realmente PDF, JPG o PNG. */
    private String validarComprobante(byte[] datos) {
        if (datos == null || datos.length == 0) {
            throw new ReglaNegocioException("Adjunta tu comprobante de domicilio (PDF, JPG o PNG)");
        }
        if (datos.length > Archivos.TAMANO_MAXIMO) {
            throw new ReglaNegocioException("El comprobante no puede pesar más de 2 MB");
        }
        String tipo = Archivos.detectarTipo(datos);
        if (tipo == null) {
            throw new ReglaNegocioException("El comprobante debe ser un archivo PDF, JPG o PNG");
        }
        return tipo;
    }

    // ------------------------------------------------------------------
    // 2. Revisión (administración)
    // ------------------------------------------------------------------

    public List<SolicitudDto> obtenerPendientes() {
        return solicitudRepository.findByEstadoOrderByFechaSolicitudAsc(SolicitudRegistroEntity.PENDIENTE).stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * Tabla "Por revisar" con el orden y los filtros que eligió la persona.
     * Columnas: nombre, paterno, materno (+ sinMaterno), torre, numero (+ piso), usuario,
     * enviada (día y rango de horas).
     */
    public Resultado<SolicitudDto> buscarPendientes(Consulta consulta) {
        return tabla()
                .texto("usuario", "Usuario", SolicitudDto::getUsuario)
                .fecha("enviada", "Enviada", SolicitudDto::getFechaSolicitud)
                .conHoras("enviada", "Hora de envío", SolicitudDto::getFechaSolicitud)
                .aplicar(obtenerPendientes(), consulta);
    }

    /** Opciones del filtro de la columna Estado del historial. */
    public static final List<String> ESTADOS_REVISADAS = List.of("Aprobada", "Rechazada");

    /**
     * Tabla "Historial" (ya revisadas). Columnas: nombre, paterno, materno (+ sinMaterno), torre,
     * numero (+ piso), estado, revisada (día y rango de horas), por (quién la revisó).
     */
    public Resultado<SolicitudDto> buscarRevisadas(Consulta consulta) {
        return tabla()
                .lista("estado", "Estado", SolicitudDto::getEstadoTexto, ESTADOS_REVISADAS)
                .fecha("revisada", "Revisada", SolicitudDto::getFechaRevision)
                .conHoras("revisada", "Hora de revisión", SolicitudDto::getFechaRevision)
                .texto("por", "Por", SolicitudDto::getRevisadoPor)
                .aplicar(obtenerRevisadas(), consulta);
    }

    private Tabla<SolicitudDto> tabla() {
        return new Tabla<SolicitudDto>()
                .texto("nombre", "Nombre", SolicitudDto::getNombre)
                .texto("paterno", "Apellido paterno", SolicitudDto::getApellidoPaterno)
                .texto("materno", "Apellido materno", SolicitudDto::getApellidoMaterno)
                .sinDato("sinMaterno", "Sin apellido materno", SolicitudDto::getApellidoMaterno)
                .torre("torre", SolicitudDto::getTorre, viviendasBusinessLayer::existeTorre)
                .numeroInterior("numero", SolicitudDto::getNumero, viviendasBusinessLayer::existeNumero)
                .piso("piso", SolicitudDto::getPiso, viviendasBusinessLayer::existePiso);
    }

    public List<SolicitudDto> obtenerRevisadas() {
        return solicitudRepository.findByEstadoNotOrderByFechaRevisionDesc(SolicitudRegistroEntity.PENDIENTE).stream()
                .map(this::toDto)
                .toList();
    }

    public long contarPendientes() {
        return solicitudRepository.countByEstado(SolicitudRegistroEntity.PENDIENTE);
    }

    public SolicitudDto obtenerPorId(int id) {
        SolicitudRegistroEntity solicitud = obtenerEntidad(id);
        SolicitudDto dto = toDto(solicitud);
        if (solicitud.getEstado().equals(SolicitudRegistroEntity.PENDIENTE)) {
            residenteRepository.findFirstByCorreoIgnoreCaseAndActivoTrue(solicitud.getCorreo())
                    .ifPresent(r -> dto.setResidenteExistente(
                            r.getNombreCompleto() + " — " + Mappers.etiqueta(r.getVivienda())));
        }
        if (solicitud.getEstado().equals(SolicitudRegistroEntity.APROBADA)) {
            dto.setPendienteActivacion(cuentaSinActivar(solicitud) != null);
        }
        return dto;
    }

    @Transactional(readOnly = true)
    public ArchivoDto obtenerComprobante(int id) {
        SolicitudRegistroEntity solicitud = obtenerEntidad(id);
        ArchivoEntity archivo = archivoRepository.findById(solicitud.getComprobanteId())
                .orElseThrow(() -> new NoEncontradoException("No se encontró el comprobante de la solicitud " + id));
        return new ArchivoDto(archivo.getNombre(), archivo.getTipo(), archivo.getDatos());
    }

    @Transactional
    public IdDto aprobar(int id, String revisadoPor) {
        SolicitudRegistroEntity solicitud = obtenerPendiente(id);

        if (usuarioRepository.existsByUsuarioIgnoreCase(solicitud.getUsuario())) {
            throw new ReglaNegocioException("El usuario '" + solicitud.getUsuario()
                    + "' ya lo tomó otra cuenta; rechaza esta solicitud para que la persona elija otro");
        }

        // Si la administración ya había registrado a esta persona (mismo correo), se usa ese registro;
        // si no, se crea el residente con los datos de la solicitud.
        ResidenteEntity residente = residenteRepository.findFirstByCorreoIgnoreCaseAndActivoTrue(solicitud.getCorreo())
                .orElse(null);
        if (residente != null) {
            if (usuarioRepository.existsByResidente_IdAndActivoTrue(residente.getId())) {
                throw new ReglaNegocioException("Ese residente ya tiene una cuenta activa");
            }
        } else {
            if (!solicitud.getVivienda().isActivo()) {
                throw new ReglaNegocioException("La vivienda de esta solicitud ya no existe; recházala");
            }
            // Pudo llenarse mientras la solicitud esperaba revisión
            viviendasBusinessLayer.validarCupo(solicitud.getVivienda(), 0);
            residente = residenteRepository.save(new ResidenteEntity(
                    solicitud.getNombre(), solicitud.getApellidoPaterno(), solicitud.getApellidoMaterno(),
                    solicitud.getCorreo(),
                    solicitud.getTelefono(), solicitud.getVivienda()));
        }

        UsuarioEntity usuario = new UsuarioEntity(solicitud.getUsuario(), solicitud.getContrasena(),
                recortar(solicitud.getNombreCompleto(), 80), "RESIDENTE");
        usuario.setResidente(residente);
        // La cuenta no sirve hasta que la persona abra el enlace que le llega por correo
        usuario.setCorreoVerificado(false);
        usuarioRepository.save(usuario);

        solicitud.setEstado(SolicitudRegistroEntity.APROBADA);
        solicitud.setFechaRevision(ahora());
        solicitud.setRevisadoPor(revisadoPor);
        solicitudRepository.save(solicitud);

        String enlace = enlaceActivacion(usuario);
        boolean enviado = enviarCorreoActivacion(solicitud, enlace, "Tu cuenta en Las Torres fue aprobada",
                "¡Tu cuenta fue aprobada!",
                "<p>La administración revisó tu solicitud para <strong>%s</strong> y la aprobó.</p>"
                        .formatted(Correos.seguro(Mappers.etiqueta(solicitud.getVivienda()))));

        return new IdDto(solicitud.getId(), "Solicitud aprobada: se creó la cuenta de " + solicitud.getUsuario()
                + avisoActivacion(enviado, solicitud.getCorreo(), enlace));
    }

    /**
     * Manda otra vez el enlace de activación (por ejemplo, si el anterior ya caducó).
     * Todos los enlaces anteriores de esa cuenta dejan de servir.
     */
    @Transactional
    public IdDto reenviarActivacion(int id) {
        SolicitudRegistroEntity solicitud = obtenerEntidad(id);
        if (!solicitud.getEstado().equals(SolicitudRegistroEntity.APROBADA)) {
            throw new ReglaNegocioException("Solo se puede reenviar el enlace de una solicitud aprobada");
        }
        UsuarioEntity usuario = cuentaSinActivar(solicitud);
        if (usuario == null) {
            throw new ReglaNegocioException("La cuenta de " + solicitud.getUsuario()
                    + " ya está activada o ya no existe; no hace falta reenviar el enlace");
        }

        String enlace = enlaceActivacion(usuario);
        boolean enviado = enviarCorreoActivacion(solicitud, enlace, "Activa tu cuenta en Las Torres",
                "Activa tu cuenta", "<p>Te enviamos un enlace nuevo para activar tu cuenta.</p>");

        return new IdDto(solicitud.getId(), "Se generó un enlace nuevo para " + solicitud.getUsuario()
                + " (los anteriores ya no sirven)" + avisoActivacion(enviado, solicitud.getCorreo(), enlace));
    }

    /** Cuenta creada por esta solicitud que sigue sin activar; null si ya se activó o se borró. */
    private UsuarioEntity cuentaSinActivar(SolicitudRegistroEntity solicitud) {
        return usuarioRepository.findByUsuarioAndActivoTrue(solicitud.getUsuario())
                .filter(u -> !u.isCorreoVerificado())
                .orElse(null);
    }

    private String enlaceActivacion(UsuarioEntity usuario) {
        return urlSistema + "/activar?token=" + activacionesBusinessLayer.crearToken(usuario);
    }

    /** Correo con el botón de activación. {@code parrafo} ya debe venir escapado. */
    private boolean enviarCorreoActivacion(SolicitudRegistroEntity solicitud, String enlace, String asunto,
            String titulo, String parrafo) {
        return notificacionService.enviarCorreo(solicitud.getCorreo(), solicitud.getNombre(), asunto,
                Correos.plantilla(titulo, """
                        <p>Hola %s:</p>
                        %s
                        <p>Para empezar a usar tu cuenta (usuario <strong>%s</strong>), confirma tu correo
                        con este botón:</p>
                        %s
                        <p style="color:#5d6b7a;font-size:13px">El enlace sirve una sola vez y caduca en 48 horas.
                        Si tú no pediste esta cuenta, ignora este correo.</p>
                        """.formatted(Correos.seguro(solicitud.getNombre()), parrafo,
                        Correos.seguro(solicitud.getUsuario()), Correos.boton(enlace, "Activar mi cuenta"))));
    }

    @Transactional
    public IdDto rechazar(int id, String motivo, String revisadoPor) {
        SolicitudRegistroEntity solicitud = obtenerPendiente(id);

        solicitud.setEstado(SolicitudRegistroEntity.RECHAZADA);
        solicitud.setMotivoRechazo(motivo.trim());
        solicitud.setFechaRevision(ahora());
        solicitud.setRevisadoPor(revisadoPor);
        solicitudRepository.save(solicitud);

        boolean enviado = notificacionService.enviarCorreo(solicitud.getCorreo(), solicitud.getNombre(),
                "Tu solicitud en Las Torres fue rechazada",
                Correos.plantilla("Tu solicitud no fue aprobada", """
                        <p>Hola %s:</p>
                        <p>La administración revisó tu solicitud para <strong>%s</strong> y no fue aprobada.</p>
                        <p><strong>Motivo:</strong> %s</p>
                        <p>Si crees que es un error, comunícate con la administración o envía una nueva solicitud en
                        <a href="%s/registro">%s/registro</a>.</p>
                        """.formatted(Correos.seguro(solicitud.getNombre()),
                        Correos.seguro(Mappers.etiqueta(solicitud.getVivienda())),
                        Correos.seguro(solicitud.getMotivoRechazo()), urlSistema, urlSistema)));

        return new IdDto(solicitud.getId(), "Solicitud rechazada" + avisoCorreo(enviado, solicitud.getCorreo()));
    }

    // ------------------------------------------------------------------

    private SolicitudRegistroEntity obtenerEntidad(int id) {
        return solicitudRepository.findById(id)
                .orElseThrow(() -> new NoEncontradoException("No existe la solicitud con id " + id));
    }

    private SolicitudRegistroEntity obtenerPendiente(int id) {
        SolicitudRegistroEntity solicitud = obtenerEntidad(id);
        if (!solicitud.getEstado().equals(SolicitudRegistroEntity.PENDIENTE)) {
            throw new ReglaNegocioException("Esta solicitud ya fue revisada (" + solicitud.getEstado().toLowerCase() + ")");
        }
        return solicitud;
    }

    private SolicitudDto toDto(SolicitudRegistroEntity e) {
        return new SolicitudDto(e.getId(), e.getNombre(), e.getApellidoPaterno(), e.getApellidoMaterno(),
                e.getCorreo(), e.getTelefono(),
                Mappers.etiqueta(e.getVivienda()), e.getUsuario(), e.getEstado(), e.getFechaSolicitud(),
                e.getFechaRevision(), e.getRevisadoPor(), e.getMotivoRechazo(), e.getComprobanteNombre(), null, false,
                e.getVivienda().getTorre(), e.getVivienda().getNumero(), e.getVivienda().getPiso());
    }

    private String avisoCorreo(boolean enviado, String correo) {
        return enviado
                ? ". Se notificó por correo a " + correo + "."
                : ". (No se envió correo: las notificaciones no están configuradas o fallaron.)";
    }

    /**
     * Si el correo no salió (Brevo sin configurar o caído), la administración ve el enlace para
     * hacérselo llegar a la persona por otro medio; la cuenta igual solo se activa al abrirlo.
     */
    private String avisoActivacion(boolean enviado, String correo, String enlace) {
        return enviado
                ? ". Se envió el enlace de activación a " + correo + "."
                : ". No se pudo enviar el correo: comparte con la persona este enlace de activación "
                        + "(sirve una vez y caduca en 48 horas): " + enlace;
    }

    private static String recortar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(ZONA_HORARIA);
    }
}
