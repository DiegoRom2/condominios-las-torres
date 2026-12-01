package mx.unam.aragon.tsp.lastorres.condominios.repositories;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;
import mx.unam.aragon.tsp.lastorres.condominios.entities.PaseEntity;

public interface IPaseRepository extends JpaRepository<PaseEntity, Integer> {

    Optional<PaseEntity> findByCodigoHash(String codigoHash);

    /**
     * Igual que findByCodigoHash, pero bloquea la fila hasta que termine la transacción.
     * Así, si dos guardias escanean el mismo QR al mismo tiempo, solo uno registra la entrada.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaseEntity p where p.codigoHash = :codigoHash")
    Optional<PaseEntity> findConBloqueoByCodigoHash(String codigoHash);

    /** Pases de los visitantes de un residente, del día más reciente al más antiguo. */
    List<PaseEntity> findByVisitante_Residente_IdOrderByFechaDescIdDesc(Integer residenteId);

    /** Un pase solo si es de un visitante de ese residente (para que nadie cancele pases ajenos). */
    Optional<PaseEntity> findByIdAndVisitante_Residente_Id(Integer id, Integer residenteId);
}
