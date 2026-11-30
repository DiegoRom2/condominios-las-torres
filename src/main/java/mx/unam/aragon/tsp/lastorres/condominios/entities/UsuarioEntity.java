package mx.unam.aragon.tsp.lastorres.condominios.entities;

import org.hibernate.annotations.ColumnDefault;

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
 * Tabla usuarios: personas que pueden iniciar sesión en el sistema.
 */
@Entity
@Table(name = "usuarios")
@Getter
@Setter
@NoArgsConstructor
public class UsuarioEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    /** Nombre con el que inicia sesión, por ejemplo "admin". */
    @Column(nullable = false, unique = true, length = 40)
    private String usuario;

    /** Contraseña cifrada con BCrypt; nunca se guarda en texto plano. */
    @Column(nullable = false, length = 100)
    private String contrasena;

    @Column(nullable = false, length = 80)
    private String nombre;

    /** ADMIN, GUARDIA o RESIDENTE. */
    @Column(nullable = false, length = 20)
    private String rol;

    @Column(nullable = false)
    private boolean activo = true;

    /** Solo en cuentas con rol RESIDENTE: a qué residente pertenece la cuenta. */
    @ManyToOne
    @JoinColumn(name = "residente_id")
    private ResidenteEntity residente;

    /**
     * false mientras la persona no da clic en el enlace de activación de su correo.
     * El DEFAULT true es para que, al agregar la columna, las cuentas que ya existían
     * (admin, guardia y residentes ya aprobados) queden activadas.
     */
    @ColumnDefault("true")
    @Column(name = "correo_verificado", nullable = false)
    private boolean correoVerificado = true;

    /** Solo residentes: si quiere recibir un correo cuando llega uno de sus visitantes. */
    @ColumnDefault("true")
    @Column(name = "avisos_llegada", nullable = false)
    private boolean avisosLlegada = true;

    /** Foto de perfil (id en la tabla archivos); null si no ha subido ninguna. */
    @Column(name = "foto_id")
    private Integer fotoId;

    public UsuarioEntity(String usuario, String contrasena, String nombre, String rol) {
        this.usuario = usuario;
        this.contrasena = contrasena;
        this.nombre = nombre;
        this.rol = rol;
    }
}
