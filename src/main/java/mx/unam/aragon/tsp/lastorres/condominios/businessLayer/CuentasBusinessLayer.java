package mx.unam.aragon.tsp.lastorres.condominios.businessLayer;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import mx.unam.aragon.tsp.lastorres.condominios.dtos.ArchivoDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.CuentaDto;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ArchivoEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.UsuarioEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.NoEncontradoException;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Archivos;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Imagenes;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IArchivoRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;

/**
 * "Mi cuenta": foto de perfil (cualquier rol) y avisos de llegada (solo residentes).
 *
 * Reglas de la foto:
 *  - Solo PNG o JPEG (revisado por el contenido, no por la extensión), de máximo 8 MB y 40 megapíxeles.
 *  - Se guarda recortada a 256x256 y codificada de nuevo, sin metadatos (se borra la ubicación GPS).
 *  - Se guarda en la tabla archivos, no en disco, porque el disco de Render se borra en cada despliegue.
 *  - La puede ver su dueño, la administración y la caseta; nadie más.
 */
@Service
public class CuentasBusinessLayer {

    private static final ZoneId ZONA_HORARIA = ZoneId.of("America/Mexico_City");

    private final IUsuarioRepository usuarioRepository;
    private final IArchivoRepository archivoRepository;
    private final TransactionTemplate transaccion;

    public CuentasBusinessLayer(IUsuarioRepository usuarioRepository, IArchivoRepository archivoRepository,
            TransactionTemplate transaccion) {
        this.usuarioRepository = usuarioRepository;
        this.archivoRepository = archivoRepository;
        this.transaccion = transaccion;
    }

    public CuentaDto obtener(String usuario) {
        UsuarioEntity entity = obtenerEntidad(usuario);
        String correo = entity.getResidente() == null ? null : entity.getResidente().getCorreo();
        return new CuentaDto(entity.getId(), entity.getUsuario(), entity.getNombre(), entity.getRol(), correo,
                entity.isAvisosLlegada(), urlFoto(entity));
    }

    /** Ruta de la foto de quien inició sesión (para la barra), o null si no tiene. */
    public String urlFotoDe(String usuario) {
        return usuarioRepository.findByUsuarioAndActivoTrue(usuario).map(CuentasBusinessLayer::urlFoto).orElse(null);
    }

    /** Fotos de los residentes con cuenta, por id de residente (para la lista del administrador). */
    public Map<Integer, String> fotosDeResidentes() {
        return usuarioRepository.findByResidenteIsNotNullAndActivoTrueAndFotoIdIsNotNull().stream()
                .collect(Collectors.toMap(u -> u.getResidente().getId(), CuentasBusinessLayer::urlFoto,
                        (primera, segunda) -> primera));
    }

    /**
     * Sin @Transactional a propósito: reescalar la foto tarda, y mientras tanto no se ocupa una de las
     * 5 conexiones a la base. Solo la parte que guarda va dentro de una transacción.
     */
    public void guardarFoto(String usuario, byte[] datos) {
        if (datos == null || datos.length == 0) {
            throw new ReglaNegocioException("Elige una foto (PNG o JPG)");
        }
        if (datos.length > Archivos.TAMANO_MAXIMO_FOTO) {
            throw new ReglaNegocioException("La foto no puede pesar más de 8 MB");
        }
        String tipo = Archivos.detectarTipo(datos);
        if (!"image/png".equals(tipo) && !"image/jpeg".equals(tipo)) {
            throw new ReglaNegocioException("La foto debe ser una imagen PNG o JPG");
        }

        byte[] foto;
        try {
            foto = Imagenes.fotoDePerfil(datos);
        } catch (IllegalArgumentException e) {
            throw new ReglaNegocioException(e.getMessage());
        }

        transaccion.executeWithoutResult(estado -> {
            UsuarioEntity entity = obtenerEntidad(usuario);
            Integer anterior = entity.getFotoId();
            ArchivoEntity archivo = archivoRepository.save(new ArchivoEntity("foto-perfil.jpg", "image/jpeg", foto,
                    LocalDateTime.now(ZONA_HORARIA)));
            entity.setFotoId(archivo.getId());
            usuarioRepository.save(entity);

            // La foto anterior ya no la usa nadie: no se deja ocupando espacio en la base
            if (anterior != null) {
                archivoRepository.deleteById(anterior);
            }
        });
    }

    @Transactional
    public void quitarFoto(String usuario) {
        UsuarioEntity entity = obtenerEntidad(usuario);
        Integer anterior = entity.getFotoId();
        if (anterior == null) {
            return;
        }
        entity.setFotoId(null);
        usuarioRepository.save(entity);
        archivoRepository.deleteById(anterior);
    }

    /** Enciende o apaga los correos de "llegó tu visita". Solo tiene sentido para residentes. */
    @Transactional
    public void cambiarAvisos(String usuario, boolean activar) {
        UsuarioEntity entity = obtenerEntidad(usuario);
        if (entity.getResidente() == null) {
            throw new ReglaNegocioException("Los avisos de llegada son solo para residentes");
        }
        entity.setAvisosLlegada(activar);
        usuarioRepository.save(entity);
    }

    /**
     * Foto de perfil de la cuenta {@code id}.
     * Solo la ve su dueño, o alguien con rol ADMIN o GUARDIA ({@code privilegiado}).
     * A cualquier otro se le responde "no encontrada", para no revelar qué cuentas tienen foto.
     */
    @Transactional(readOnly = true)
    public ArchivoDto obtenerFoto(int id, String solicitante, boolean privilegiado) {
        UsuarioEntity entity = usuarioRepository.findByIdAndActivoTrue(id)
                .filter(u -> privilegiado || u.getUsuario().equals(solicitante))
                .filter(u -> u.getFotoId() != null)
                .orElseThrow(() -> new NoEncontradoException("No se encontró la foto"));
        ArchivoEntity archivo = archivoRepository.findById(entity.getFotoId())
                .orElseThrow(() -> new NoEncontradoException("No se encontró la foto"));
        return new ArchivoDto(archivo.getNombre(), archivo.getTipo(), archivo.getDatos());
    }

    private UsuarioEntity obtenerEntidad(String usuario) {
        return usuarioRepository.findByUsuarioAndActivoTrue(usuario)
                .orElseThrow(() -> new NoEncontradoException("No se encontró tu cuenta"));
    }

    /**
     * El "?v=" cambia cada vez que se sube otra foto: como el navegador guarda la foto 5 minutos,
     * así nunca muestra la anterior.
     */
    private static String urlFoto(UsuarioEntity u) {
        return u.getFotoId() == null ? null : "/cuentas/" + u.getId() + "/foto?v=" + u.getFotoId();
    }
}
