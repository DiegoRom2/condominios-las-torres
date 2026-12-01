package mx.unam.aragon.tsp.lastorres.condominios.repositories;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import mx.unam.aragon.tsp.lastorres.condominios.entities.UsuarioEntity;

public interface IUsuarioRepository extends JpaRepository<UsuarioEntity, Integer> {

    Optional<UsuarioEntity> findByUsuarioAndActivoTrue(String usuario);

    /** ¿Ya existe una cuenta con ese nombre de usuario (activa o no)? */
    boolean existsByUsuarioIgnoreCase(String usuario);

    /** ¿El residente ya tiene una cuenta activa? */
    boolean existsByResidente_IdAndActivoTrue(Integer residenteId);

    /** Cuentas activas ligadas a un residente (para desactivarlas si se borra el residente). */
    List<UsuarioEntity> findByResidente_IdAndActivoTrue(Integer residenteId);

    Optional<UsuarioEntity> findByIdAndActivoTrue(Integer id);

    /**
     * ¿El residente tiene una cuenta activa, con el correo verificado y los avisos de llegada encendidos?
     * Solo entonces se le avisa por correo cuando llega un visitante.
     */
    boolean existsByResidente_IdAndActivoTrueAndCorreoVerificadoTrueAndAvisosLlegadaTrue(Integer residenteId);

    /**
     * ¿El residente tiene una cuenta activa con el correo verificado?
     * Para avisos de seguridad (como un pase rechazado en la caseta), que no se pueden apagar.
     */
    boolean existsByResidente_IdAndActivoTrueAndCorreoVerificadoTrue(Integer residenteId);

    /** Cuentas de residentes con foto de perfil (para la lista de residentes del administrador). */
    List<UsuarioEntity> findByResidenteIsNotNullAndActivoTrueAndFotoIdIsNotNull();
}
