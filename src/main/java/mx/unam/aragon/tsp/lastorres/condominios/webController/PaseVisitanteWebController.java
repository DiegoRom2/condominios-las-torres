package mx.unam.aragon.tsp.lastorres.condominios.webController;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import jakarta.servlet.http.HttpServletResponse;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.PasesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseVisitanteDto;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tokens;

/**
 * Página del pase para la visita (pública: la visita no tiene cuenta). Se entra con el enlace
 * /pase/CODIGO que le manda el residente.
 *
 * - GET  /pase/{codigo}         muestra el pase. Si nadie lo ha abierto, solo muestra el botón "Abrir mi pase".
 * - POST /pase/{codigo}/abrir   liga el pase a este celular (con una cookie).
 * - GET  /pase/{codigo}/qr      el QR actual en JSON; la página lo pide cada vez que cambia (cada 30 s).
 *
 * Abrir es un POST a propósito: WhatsApp y otras apps abren los enlaces por su cuenta para armar la vista
 * previa. Si el GET ligara el pase, se quedaría ligado al servidor de WhatsApp y no al celular de la visita.
 */
@Controller
public class PaseVisitanteWebController {

    /** Cookie que identifica a este celular; un mismo celular la usa para todos sus pases. */
    private static final String COOKIE = "dispositivo_pase";

    private final PasesBusinessLayer pasesBusinessLayer;
    private final boolean conHttps;

    public PaseVisitanteWebController(PasesBusinessLayer pasesBusinessLayer,
            @Value("${app.url:http://localhost:8081}") String urlSistema) {
        this.pasesBusinessLayer = pasesBusinessLayer;
        this.conHttps = urlSistema.startsWith("https");
    }

    @GetMapping("/pase/{codigo}")
    public String verPase(@PathVariable String codigo,
            @CookieValue(name = COOKIE, required = false) String dispositivo, Model model) {
        model.addAttribute("pase", pasesBusinessLayer.paraVisitante(codigo, dispositivo));
        model.addAttribute("codigo", codigo);
        return "pase-visitante";
    }

    @PostMapping("/pase/{codigo}/abrir")
    public String abrir(@PathVariable String codigo, @CookieValue(name = COOKIE, required = false) String dispositivo,
            HttpServletResponse respuesta, Model model) {
        if (dispositivo == null || dispositivo.isBlank() || dispositivo.length() > 100) {
            dispositivo = Tokens.generar();
            ResponseCookie cookie = ResponseCookie.from(COOKIE, dispositivo)
                    .path("/pase")
                    .maxAge(Duration.ofDays(60))
                    .httpOnly(true)        // el JavaScript de la página no la puede leer
                    .secure(conHttps)      // en Render solo viaja por HTTPS
                    .sameSite("Lax")
                    .build();
            respuesta.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        }
        try {
            pasesBusinessLayer.abrir(codigo, dispositivo);
        } catch (ReglaNegocioException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("pase", pasesBusinessLayer.paraVisitante(codigo, dispositivo));
            model.addAttribute("codigo", codigo);
            return "pase-visitante";
        }
        return "redirect:/pase/" + codigo;
    }

    @GetMapping("/pase/{codigo}/qr")
    @ResponseBody
    public ResponseEntity<PaseVisitanteDto> qrActual(@PathVariable String codigo,
            @CookieValue(name = COOKIE, required = false) String dispositivo) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(pasesBusinessLayer.paraVisitante(codigo, dispositivo));
    }
}
