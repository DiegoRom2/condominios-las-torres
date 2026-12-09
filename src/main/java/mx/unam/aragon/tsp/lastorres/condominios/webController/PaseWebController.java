package mx.unam.aragon.tsp.lastorres.condominios.webController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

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
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseDto;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.PaseNuevoDto;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;
import mx.unam.aragon.tsp.lastorres.condominios.seguridad.SesionActual;

/**
 * Pases de entrada con QR (residente y caseta). La página de la visita está en PaseVisitanteWebController.
 * - /mis-visitantes/{id}/pase y /mis-pases: el residente genera, comparte, libera y cancela pases.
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

    /** Los parámetros de la URL traen el orden y los filtros que se eligieron con las flechitas. */
    @GetMapping("/mis-pases")
    public String misPases(@RequestParam Map<String, String> parametros, Authentication autenticacion, Model model) {
        if (model.getAttribute("paseNuevo") instanceof PaseNuevoDto pase) {
            model.addAttribute("enlacePaseNuevo", pasesBusinessLayer.enlaceVisitante(pase.codigo()));
        }
        Consulta consulta = Consulta.de(parametros);
        model.addAttribute("consulta", consulta);
        model.addAttribute("tabla", pasesBusinessLayer.buscarDeResidente(sesionActual.residenteId(autenticacion), consulta));
        model.addAttribute("estados", PaseDto.ESTADOS);
        model.addAttribute("enlaces", PaseDto.ENLACES);
        return "residente/pases";
    }

    /** Página de un pase (botón "Ver"): estado, visitante, quién lo rechazó o canceló y por qué. */
    @GetMapping("/mis-pases/{id}")
    public String verMiPase(@PathVariable int id, Authentication autenticacion, Model model) {
        model.addAttribute("pase", pasesBusinessLayer.obtenerPropio(id, sesionActual.residenteId(autenticacion)));
        return "residente/pase";
    }

    @PostMapping("/mis-pases/{id}/cancelar")
    public String cancelarPase(@PathVariable int id, Authentication autenticacion, RedirectAttributes redirect) {
        try {
            pasesBusinessLayer.cancelar(id, sesionActual.residenteId(autenticacion));
            redirect.addFlashAttribute("mensaje", "Pase QR cancelado: ya no sirve para entrar");
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/mis-pases";
    }

    @PostMapping("/mis-pases/{id}/liberar")
    public String liberarCelular(@PathVariable int id, Authentication autenticacion, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("mensaje",
                    pasesBusinessLayer.liberarCelular(id, sesionActual.residenteId(autenticacion)).getMensaje());
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/mis-pases";
    }

    // ---------------------------------------------------------------- Caseta

    /** A esta pantalla llega el guardia al escanear el QR con la cámara de su celular. */
    @GetMapping("/caseta/pase")
    public String verPase(@RequestParam(name = "p", required = false) Integer paseId,
            @RequestParam(name = "t", required = false) String codigoTemporal, Model model) {
        model.addAttribute("pase", pasesBusinessLayer.consultar(paseId, codigoTemporal));
        model.addAttribute("paseId", paseId);
        model.addAttribute("codigoTemporal", codigoTemporal);
        return "caseta/pase";
    }

    @PostMapping("/caseta/pase/entrada")
    public String entradaConPase(@RequestParam("p") Integer paseId, @RequestParam("t") String codigoTemporal,
            @RequestParam(required = false) String motivo, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("mensaje",
                    pasesBusinessLayer.registrarEntrada(paseId, codigoTemporal, motivo).getMensaje());
            return "redirect:/caseta";
        } catch (ReglaNegocioException e) {
            return regresarAlPase(paseId, codigoTemporal, e, redirect);
        }
    }

    @PostMapping("/caseta/pase/rechazar")
    public String rechazarPase(@RequestParam("p") Integer paseId, @RequestParam("t") String codigoTemporal,
            @RequestParam(required = false) String motivo, Authentication autenticacion, RedirectAttributes redirect) {
        String quien = WebAdvice.tieneRol(autenticacion, "ADMIN") ? PasesBusinessLayer.ADMIN : PasesBusinessLayer.GUARDIA;
        try {
            redirect.addFlashAttribute("mensaje",
                    pasesBusinessLayer.rechazar(paseId, codigoTemporal, motivo, quien).getMensaje());
            return "redirect:/caseta";
        } catch (ReglaNegocioException e) {
            return regresarAlPase(paseId, codigoTemporal, e, redirect);
        }
    }

    // ---------------------------------------------------------------- Apoyo

    private String regresarAlPase(Integer paseId, String codigoTemporal, ReglaNegocioException e,
            RedirectAttributes redirect) {
        redirect.addFlashAttribute("error", e.getMessage());
        redirect.addAttribute("p", paseId);
        redirect.addAttribute("t", codigoTemporal);
        return "redirect:/caseta/pase";
    }

    private String formularioPase(int visitanteId, int residenteId, Model model) {
        // obtenerPropio responde 404 si el visitante no es de este residente
        model.addAttribute("visitante", visitantesBusinessLayer.obtenerPropio(visitanteId, residenteId));
        LocalDate hoy = LocalDate.now(ZONA_HORARIA);
        model.addAttribute("hoy", hoy);
        model.addAttribute("maximo", hoy.plusDays(30));
        return "residente/pase-nuevo";
    }
}
