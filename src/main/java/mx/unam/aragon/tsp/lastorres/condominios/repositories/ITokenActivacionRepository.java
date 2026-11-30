package mx.unam.aragon.tsp.lastorres.condominios.repositories;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;
import mx.unam.aragon.tsp.lastorres.condominios.entities.TokenActivacionEntity;

public interface ITokenActivacionRepository extends JpaRepository<TokenActivacionEntity, Integer> {

    Optional<TokenActivacionEntity> findByHash(String hash);

    /** Igual que findByHash, pero bloquea la fila hasta que termine la transacción (para gastarlo una sola vez). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TokenActivacionEntity t where t.hash = :hash")
    Optional<TokenActivacionEntity> findConBloqueoByHash(String hash);

    /** Borra todos los tokens de un usuario (al reenviar el enlace, los anteriores dejan de servir). */
    @Modifying
    @Query("delete from TokenActivacionEntity t where t.usuario.id = :usuarioId")
    void borrarDeUsuario(Integer usuarioId);

    /** Borra los tokens de un usuario que no se usaron (cuando ya activó su cuenta con otro). */
    @Modifying
    @Query("delete from TokenActivacionEntity t where t.usuario.id = :usuarioId and t.fechaUso is null")
    void borrarSinUsarDeUsuario(Integer usuarioId);
}
