package mx.unam.aragon.tsp.lastorres.condominios.seguridad;

import java.io.IOException;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mx.unam.aragon.tsp.lastorres.condominios.entities.SolicitudRegistroEntity;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.ISolicitudRegistroRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;

/**
 * Qué mostrar cuando un inicio de sesión falla.
 *
 * Si la persona tiene una solicitud de registro y escribió bien la contraseña que eligió,
 * se le dice si su cuenta sigue en revisión, si fue rechazada o si ya se aprobó pero le falta
 * activarla con el enlace del correo. Se revisa la contraseña
 * para que nadie pueda averiguar qué usuarios existen probando nombres.
 */
@Component
public class LoginFallidoHandler implements AuthenticationFailureHandler {

    private final ISolicitudRegistroRepository solicitudRepository;
    private final IUsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;

    public LoginFallidoHandler(ISolicitudRegistroRepository solicitudRepository, IUsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder) {
        this.solicitudRepository = solicitudRepository;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException excepcion) throws IOException {
        String usuario = request.getParameter("username");
        String contrasena = request.getParameter("password");
        String destino = "/login?error";

        if (usuario != null && contrasena != null && !usuario.isBlank()) {
            // Cuenta aprobada que todavía no se activa con el enlace del correo
            var cuenta = usuarioRepository.findByUsuarioAndActivoTrue(usuario.trim().toLowerCase());
            if (cuenta.isPresent() && !cuenta.get().isCorreoVerificado()
                    && passwordEncoder.matches(contrasena, cuenta.get().getContrasena())) {
                response.sendRedirect(request.getContextPath() + "/login?sinActivar");
                return;
            }

            var solicitud = solicitudRepository.findFirstByUsuarioIgnoreCaseOrderByFechaSolicitudDesc(usuario.trim());
            if (solicitud.isPresent() && passwordEncoder.matches(contrasena, solicitud.get().getContrasena())) {
                String estado = solicitud.get().getEstado();
                if (SolicitudRegistroEntity.PENDIENTE.equals(estado)) {
                    destino = "/login?pendiente";
                } else if (SolicitudRegistroEntity.RECHAZADA.equals(estado)) {
                    destino = "/login?rechazada";
                }
            }
        }
        response.sendRedirect(request.getContextPath() + destino);
    }
}
