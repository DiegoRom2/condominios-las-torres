package mx.unam.aragon.tsp.lastorres.condominios.businessLayer;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import mx.unam.aragon.tsp.lastorres.condominios.entities.TokenActivacionEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.UsuarioEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tokens;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.ITokenActivacionRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;

/**
 * Activación de cuentas por correo.
 *
 * Al aprobar una solicitud, la cuenta se crea con el correo SIN verificar y se manda un enlace
 * con un token. La cuenta solo sirve después de abrir ese enlace, y así se comprueba que el correo
 * es de verdad de quien pidió la cuenta.
 *
 * Reglas del token:
 *  - aleatorio (SecureRandom, 256 bits) y guardado solo como hash SHA-256;
 *  - caduca 48 horas después de crearse;
 *  - sirve una sola vez;
 *  - al crear uno nuevo (reenviar el enlace), todos los anteriores de ese usuario dejan de servir.
 */
@Service
public class ActivacionesBusinessLayer {

    public static final Duration VIGENCIA = Duration.ofHours(48);

    /** Mismo mensaje para token inexistente, usado o caducado: no se da pista de cuál fue. */
    public static final String ENLACE_INVALIDO =
            "El enlace de activación no es válido o ya caducó. Pide a la administración que te envíe uno nuevo.";

    private static final ZoneId ZONA_HORARIA = ZoneId.of("America/Mexico_City");

    private final ITokenActivacionRepository tokenRepository;
    private final IUsuarioRepository usuarioRepository;

    public ActivacionesBusinessLayer(ITokenActivacionRepository tokenRepository, IUsuarioRepository usuarioRepository) {
        this.tokenRepository = tokenRepository;
        this.usuarioRepository = usuarioRepository;
    }

    /**
     * Crea un token nuevo para el usuario y borra todos los que tenía antes.
     *
     * @return el token en claro, para ponerlo en el enlace del correo (no se guarda en ningún lado)
     */
    @Transactional
    public String crearToken(UsuarioEntity usuario) {
        tokenRepository.borrarDeUsuario(usuario.getId());
        String token = Tokens.generar();
        LocalDateTime ahora = ahora();
        tokenRepository.save(new TokenActivacionEntity(usuario, Tokens.hash(token), ahora, ahora.plus(VIGENCIA)));
        return token;
    }

    /** ¿El enlace todavía sirve? Solo revisa; no lo gasta (para la página que muestra el botón). */
    @Transactional(readOnly = true)
    public boolean esVigente(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        return tokenRepository.findByHash(Tokens.hash(token))
                .filter(this::sirve)
                .isPresent();
    }

    /**
     * Activa la cuenta y gasta el token.
     *
     * @return el nombre de usuario activado
     * @throws ReglaNegocioException si el token no existe, ya se usó o ya caducó
     */
    @Transactional
    public String activar(String token) {
        if (token == null || token.isBlank()) {
            throw new ReglaNegocioException(ENLACE_INVALIDO);
        }
        // Con bloqueo de fila: si se da doble clic, la segunda petición espera y ya ve el token usado
        TokenActivacionEntity entity = tokenRepository.findConBloqueoByHash(Tokens.hash(token))
                .filter(this::sirve)
                .orElseThrow(() -> new ReglaNegocioException(ENLACE_INVALIDO));

        UsuarioEntity usuario = entity.getUsuario();
        usuario.setCorreoVerificado(true);
        usuarioRepository.save(usuario);

        entity.setFechaUso(ahora());
        tokenRepository.save(entity);
        tokenRepository.borrarSinUsarDeUsuario(usuario.getId());

        return usuario.getUsuario();
    }

    /** El token sirve si no se ha usado, no ha caducado y la cuenta sigue activa. */
    private boolean sirve(TokenActivacionEntity entity) {
        return entity.getFechaUso() == null
                && ahora().isBefore(entity.getExpira())
                && entity.getUsuario().isActivo();
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(ZONA_HORARIA);
    }
}
