package mx.unam.aragon.tsp.lastorres.condominios.entities;

import java.time.LocalDate;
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
 * Tabla pases: pase de entrada con QR que un residente genera para uno de sus visitantes.
 *
 * El residente le manda a su visita un enlace (/pase/CODIGO). El código del enlace solo existe en
 * ese mensaje; aquí se guarda su hash SHA-256 (igual que los enlaces de activación). Así, aunque
 * alguien leyera la base de datos, no podría armar un enlace válido.
 *
 * El enlace se queda en el primer celular que lo abre (dispositivoHash), y ahí se muestra un QR
 * que cambia cada 30 segundos (ver CodigosTemporales).
 *
 * Un pase sirve un solo día y una sola vez: al registrar la entrada queda usado.
 */
@Entity
@Table(name = "pases")
@Getter
@Setter
@NoArgsConstructor
public class PaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    /** Visitante para quien es el pase (el residente que lo autorizó se saca de aquí). */
    @ManyToOne(optional = false)
    @JoinColumn(name = "visitante_id", nullable = false)
    private VisitanteEntity visitante;

    /** SHA-256 del código del enlace que recibe la visita, en hexadecimal (64 caracteres). */
    @Column(name = "codigo_hash", nullable = false, unique = true, length = 64)
    private String codigoHash;

    /** Día en que el pase es válido. */
    @Column(nullable = false)
    private LocalDate fecha;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion;

    /**
     * SHA-256 de la cookie del primer celular que abrió el enlace; null si nadie lo ha abierto.
     * El QR solo se muestra en ese celular: si reenvían el enlace, en otro celular no sirve.
     */
    @Column(name = "dispositivo_hash", length = 64)
    private String dispositivoHash;

    /** Cuándo se registró la entrada con este pase; null si todavía no se usa. */
    @Column(name = "fecha_uso")
    private LocalDateTime fechaUso;

    /** Cuándo se canceló (lo canceló el residente o lo rechazó la caseta); null si sigue activo. */
    @Column(name = "fecha_cancelacion")
    private LocalDateTime fechaCancelacion;

    /** Por qué se canceló, para mostrárselo al residente y a la caseta. */
    @Column(name = "motivo_cancelacion", length = 200)
    private String motivoCancelacion;

    /** Quién lo canceló o rechazó: RESIDENTE, GUARDIA o ADMIN; null si sigue activo. */
    @Column(name = "cancelado_por", length = 20)
    private String canceladoPor;

    public PaseEntity(VisitanteEntity visitante, String codigoHash, LocalDate fecha, LocalDateTime fechaCreacion) {
        this.visitante = visitante;
        this.codigoHash = codigoHash;
        this.fecha = fecha;
        this.fechaCreacion = fechaCreacion;
    }
}
