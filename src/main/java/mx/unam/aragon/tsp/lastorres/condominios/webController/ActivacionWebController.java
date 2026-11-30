package mx.unam.aragon.tsp.lastorres.condominios.webController;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.ActivacionesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;

/**
 * Enlace de activación que llega por correo (público: la cuenta todavía no sirve para iniciar sesión).
 *
 * Se hace en dos pasos a propósito:
 *  - GET /activar?token=...  solo muestra una página con el botón "Activar mi cuenta".
 *  - POST /activar           es lo que de verdad activa la cuenta y gasta el token.
 * Algunos programas de correo (por ejemplo Outlook) abren solos los enlaces para revisar que no sean
 * peligrosos; si el GET activara la cuenta, gastarían el token antes que la persona.
 */
@Controller
@RequestMapping("/activar")
public class ActivacionWebController {

    private final ActivacionesBusinessLayer activacionesBusinessLayer;

    public ActivacionWebController(ActivacionesBusinessLayer activacionesBusinessLayer) {
        this.activacionesBusinessLayer = activacionesBusinessLayer;
    }

    @GetMapping
    public String confirmar(@RequestParam(name = "token", required = false) String token, Model model) {
        if (activacionesBusinessLayer.esVigente(token)) {
            model.addAttribute("token", token);
        } else {
            model.addAttribute("error", ActivacionesBusinessLayer.ENLACE_INVALIDO);
        }
        return "activar";
    }

    @PostMapping
    public String activar(@RequestParam(name = "token", required = false) String token, Model model) {
        try {
            activacionesBusinessLayer.activar(token);
        } catch (ReglaNegocioException e) {
            model.addAttribute("error", e.getMessage());
            return "activar";
        }
        return "redirect:/login?activada";
    }
}
