package mx.unam.aragon.tsp.lastorres.condominios.webController;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.PasesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.VisitantesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseNuevoDto;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.CodigosQr;
import mx.unam.aragon.tsp.lastorres.condominios.seguridad.SesionActual;

/**
 * Pases de entrada con QR.
 * - /mis-visitantes/{id}/pase y /mis-pases: el residente genera, comparte y cancela pases.
 * - /caseta/pase: el guardia abre el pase al escanear el QR y registra la entrada o lo rechaza.
 *
 * Los permisos por rol están en SecurityConfig.
 */
@Controller
public class PaseWebController {

    private static final ZoneId ZONA_HORARIA = ZoneId.of("America/Mexico_City");

    private final PasesBusinessLayer pasesBusinessLayer;
    private final VisitantesBusinessLayer visitantesBusinessLayer;
    private final SesionActual sesionActual;

    public PaseWebController(PasesBusinessLayer pasesBusinessLayer, VisitantesBusinessLayer visitantesBusinessLayer,
            SesionActual sesionActual) {
        this.pasesBusinessLayer = pasesBusinessLayer;
        this.visitantesBusinessLayer = visitantesBusinessLayer;
        this.sesionActual = sesionActual;
    }

    // ---------------------------------------------------------------- Residente

    @GetMapping("/mis-visitantes/{id}/pase")
    public String nuevoPase(@PathVariable int id, Authentication autenticacion, Model model) {
        return formularioPase(id, sesionActual.residenteId(autenticacion), model);
    }

    @PostMapping("/mis-visitantes/{id}/pase")
    public String crearPase(@PathVariable int id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            Authentication autenticacion, Model model, RedirectAttributes redirect) {
        int residenteId = sesionActual.residenteId(autenticacion);
        try {
            PaseNuevoDto pase = pasesBusinessLayer.crear(id, residenteId, fecha);
            // El código solo vive en este aviso de una sola vez: en la base queda su hash
            redirect.addFlashAttribute("paseNuevo", pase);
            return "redirect:/mis-pases";
        } catch (ReglaNegocioException e) {
            model.addAttribute("error", e.getMessage());
            return formularioPase(id, residenteId, model);
        }
    }

    @GetMapping("/mis-pases")
    public String misPases(Authentication autenticacion, Model model) {
        if (model.getAttribute("paseNuevo") instanceof PaseNuevoDto pase) {
            model.addAttribute("qrPaseNuevo", CodigosQr.dataUrl(pasesBusinessLayer.enlaceCaseta(pase.codigo())));
            model.addAttribute("archivoPaseNuevo", "pase-" + sinAcentos(pase.visitante()) + "-" + pase.fecha() + ".png");
        }
        model.addAttribute("pases", pasesBusinessLayer.obtenerDeResidente(sesionActual.residenteId(autenticacion)));
        return "residente/pases";
    }

    @PostMapping("/mis-pases/{id}/cancelar")
    public String cancelarPase(@PathVariable int id, Authentication autenticacion, RedirectAttributes redirect) {
        try {
            pasesBusinessLayer.cancelar(id, sesionActual.residenteId(autenticacion));
            redirect.addFlashAttribute("mensaje", "Pase cancelado: ya no sirve para entrar");
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/mis-pases";
    }

    // ---------------------------------------------------------------- Caseta

    /** A esta pantalla llega el guardia al escanear el QR con la cámara de su celular. */
    @GetMapping("/caseta/pase")
    public String verPase(@RequestParam(name = "c", required = false) String codigo, Model model) {
        model.addAttribute("pase", pasesBusinessLayer.consultar(codigo));
        model.addAttribute("codigo", codigo);
        return "caseta/pase";
    }

    @PostMapping("/caseta/pase/entrada")
    public String entradaConPase(@RequestParam("c") String codigo, @RequestParam(required = false) String motivo,
            RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("mensaje", pasesBusinessLayer.registrarEntrada(codigo, motivo).getMensaje());
            return "redirect:/caseta";
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addAttribute("c", codigo);
            return "redirect:/caseta/pase";
        }
    }

    @PostMapping("/caseta/pase/rechazar")
    public String rechazarPase(@RequestParam("c") String codigo, @RequestParam(required = false) String motivo,
            RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("mensaje", pasesBusinessLayer.rechazar(codigo, motivo).getMensaje());
            return "redirect:/caseta";
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addAttribute("c", codigo);
            return "redirect:/caseta/pase";
        }
    }

    // ---------------------------------------------------------------- Apoyo

    private String formularioPase(int visitanteId, int residenteId, Model model) {
        // obtenerPropio responde 404 si el visitante no es de este residente
        model.addAttribute("visitante", visitantesBusinessLayer.obtenerPropio(visitanteId, residenteId));
        LocalDate hoy = LocalDate.now(ZONA_HORARIA);
        model.addAttribute("hoy", hoy);
        model.addAttribute("maximo", hoy.plusDays(30));
        return "residente/pase-nuevo";
    }

    /** "Ana Torres Díaz" -> "ana-torres-diaz", para el nombre del archivo que se descarga. */
    private static String sinAcentos(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z0-9]+", "-")
                .replaceAll("(^-|-$)", "")
                .toLowerCase();
    }
}
