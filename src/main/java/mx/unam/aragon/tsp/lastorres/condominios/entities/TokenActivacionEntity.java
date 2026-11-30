package mx.unam.aragon.tsp.lastorres.condominios.entities;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Tabla tokens_activacion: enlaces de un solo uso que se mandan por correo al aprobar una cuenta.
 *
 * El token en claro solo viaja en el correo; aquí se guarda su hash SHA-256.
 * Así, aunque alguien leyera la base de datos, no podría armar un enlace válido.
 */
@Entity
@Table(name = "tokens_activacion")
@Getter
@Setter
@NoArgsConstructor
public class TokenActivacionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private UsuarioEntity usuario;

    /** SHA-256 del token, en hexadecimal (64 caracteres). */
    @Column(nullable = false, unique = true, length = 64)
    private String hash;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion;

    /** Después de esta fecha el enlace ya no sirve (48 horas después de crearlo). */
    @Column(nullable = false)
    private LocalDateTime expira;

    /** Cuándo se usó; null si todavía no se usa. Un token usado no vuelve a servir. */
    @Column(name = "fecha_uso")
    private LocalDateTime fechaUso;

    public TokenActivacionEntity(UsuarioEntity usuario, String hash, LocalDateTime fechaCreacion, LocalDateTime expira) {
        this.usuario = usuario;
        this.hash = hash;
        this.fechaCreacion = fechaCreacion;
        this.expira = expira;
    }
}
