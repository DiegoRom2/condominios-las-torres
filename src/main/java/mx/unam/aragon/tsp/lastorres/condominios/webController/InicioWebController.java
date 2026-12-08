package mx.unam.aragon.tsp.lastorres.condominios.webController;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pantalla de login y a dónde lleva el inicio según el rol.
 */
@Controller
public class InicioWebController {

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    /**
     * El inicio del administrador y del guardia es la caseta (ahí están los contadores);
     * el residente no ve el resumen del condominio, solo lo suyo.
     */
    @GetMapping("/")
    public String inicio(Authentication autenticacion) {
        return WebAdvice.tieneRol(autenticacion, "RESIDENTE") ? "redirect:/mis-visitantes" : "redirect:/caseta";
    }
}
