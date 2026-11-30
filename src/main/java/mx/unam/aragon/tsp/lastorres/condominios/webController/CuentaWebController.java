package mx.unam.aragon.tsp.lastorres.condominios.webController;

import java.io.IOException;
import java.time.Duration;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.CuentasBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.ArchivoDto;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;

/**
 * Pantalla "Mi cuenta" (cualquier rol) y fotos de perfil.
 *
 * La cuenta que se modifica SIEMPRE es la de la sesión: ningún formulario manda un id de usuario.
 */
@Controller
public class CuentaWebController {

    private final CuentasBusinessLayer cuentasBusinessLayer;

    public CuentaWebController(CuentasBusinessLayer cuentasBusinessLayer) {
        this.cuentasBusinessLayer = cuentasBusinessLayer;
    }

    @GetMapping("/mi-cuenta")
    public String miCuenta(Authentication autenticacion, Model model) {
        model.addAttribute("cuenta", cuentasBusinessLayer.obtener(autenticacion.getName()));
        return "cuenta";
    }

    @PostMapping("/mi-cuenta/foto")
    public String subirFoto(@RequestParam(name = "foto", required = false) MultipartFile foto,
            Authentication autenticacion, RedirectAttributes redirect) {
        try {
            cuentasBusinessLayer.guardarFoto(autenticacion.getName(), foto == null ? null : foto.getBytes());
            redirect.addFlashAttribute("mensaje", "Foto de perfil actualizada");
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        } catch (IOException e) {
            redirect.addFlashAttribute("error", "No se pudo leer la foto; intenta de nuevo");
        }
        return "redirect:/mi-cuenta";
    }

    @PostMapping("/mi-cuenta/foto/borrar")
    public String quitarFoto(Authentication autenticacion, RedirectAttributes redirect) {
        cuentasBusinessLayer.quitarFoto(autenticacion.getName());
        redirect.addFlashAttribute("mensaje", "Se quitó tu foto de perfil");
        return "redirect:/mi-cuenta";
    }

    /** Casilla "avisarme cuando llegue una visita". Si no viene marcada, el navegador no la manda: false. */
    @PostMapping("/mi-cuenta/avisos")
    public String cambiarAvisos(@RequestParam(name = "avisosLlegada", defaultValue = "false") boolean activar,
            Authentication autenticacion, RedirectAttributes redirect) {
        try {
            cuentasBusinessLayer.cambiarAvisos(autenticacion.getName(), activar);
            redirect.addFlashAttribute("mensaje", activar
                    ? "Te avisaremos por correo cuando llegue una de tus visitas"
                    : "Ya no te avisaremos por correo cuando llegue una visita");
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/mi-cuenta";
    }

    /**
     * Foto de perfil. Solo su dueño, ADMIN o GUARDIA; a los demás, 404.
     * El navegador la puede guardar 5 minutos (private: nunca en cachés compartidas);
     * la URL lleva "?v=" para que una foto nueva no espere a que caduque la anterior.
     */
    @GetMapping("/cuentas/{id}/foto")
    public ResponseEntity<byte[]> foto(@PathVariable int id, Authentication autenticacion) {
        boolean privilegiado = WebAdvice.tieneRol(autenticacion, "ADMIN") || WebAdvice.tieneRol(autenticacion, "GUARDIA");
        ArchivoDto foto = cuentasBusinessLayer.obtenerFoto(id, autenticacion.getName(), privilegiado);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(foto.getTipo()))
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                .body(foto.getDatos());
    }
}
