package mx.unam.aragon.tsp.lastorres.condominios.webController;

import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.AccesosBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.PasesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.VisitantesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import org.springframework.web.bind.annotation.RequestParam;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.ResidentesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.ViviendasBusinessLayer;

/**
 * Pantallas de la caseta de vigilancia (guardia y administrador):
 * registrar entradas y salidas, y consultar la bitácora.
 */
@Controller
public class CasetaWebController {

    private final AccesosBusinessLayer accesosBusinessLayer;
    private final VisitantesBusinessLayer visitantesBusinessLayer;
    private final ViviendasBusinessLayer viviendasBusinessLayer;
    private final ResidentesBusinessLayer residentesBusinessLayer;
    private final PasesBusinessLayer pasesBusinessLayer;

    public CasetaWebController(AccesosBusinessLayer accesosBusinessLayer,
            VisitantesBusinessLayer visitantesBusinessLayer,
            ViviendasBusinessLayer viviendasBusinessLayer,
            ResidentesBusinessLayer residentesBusinessLayer,
            PasesBusinessLayer pasesBusinessLayer) {
        this.accesosBusinessLayer = accesosBusinessLayer;
        this.visitantesBusinessLayer = visitantesBusinessLayer;
        this.viviendasBusinessLayer = viviendasBusinessLayer;
        this.residentesBusinessLayer = residentesBusinessLayer;
        this.pasesBusinessLayer = pasesBusinessLayer;
    }

    /** Los parámetros de la URL traen el orden y los filtros de la tabla "Dentro del condominio". */
    @GetMapping("/caseta")
    public String caseta(@RequestParam Map<String, String> parametros, Model model) {
        model.addAttribute("entrada", new AccesoDtoIn());
        return vistaCaseta(Consulta.de(parametros), model);
    }

    /**
     * Si autorizar una entrada falla, la página se queda en /caseta/entrada; las flechitas de la tabla
     * piden esa misma dirección, así que se regresa a /caseta con el mismo orden y filtros.
     */
    @GetMapping("/caseta/entrada")
    public String volverACaseta(HttpServletRequest peticion) {
        return "redirect:/caseta" + (peticion.getQueryString() == null ? "" : "?" + peticion.getQueryString());
    }

    @PostMapping("/caseta/entrada")
    public String registrarEntrada(@Valid @ModelAttribute("entrada") AccesoDtoIn dtoIn, BindingResult errores,
            Model model, RedirectAttributes redirect) {
        if (errores.hasErrors()) {
            return vistaCaseta(Consulta.vacia(), model);
        }
        try {
            accesosBusinessLayer.registrarEntrada(dtoIn);
        } catch (ReglaNegocioException e) {
            model.addAttribute("error", e.getMessage());
            return vistaCaseta(Consulta.vacia(), model);
        }
        redirect.addFlashAttribute("mensaje", "Entrada autorizada");
        return "redirect:/caseta";
    }

    @PostMapping("/caseta/{id}/salida")
    public String registrarSalida(@PathVariable int id, RedirectAttributes redirect) {
        try {
            accesosBusinessLayer.registrarSalida(id);
            redirect.addFlashAttribute("mensaje", "Salida autorizada");
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/caseta";
    }

    @PostMapping("/bitacora/{id}/anular-salida")
    public String anularSalida(@PathVariable int id, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("mensaje", accesosBusinessLayer.anularSalida(id).getMensaje());
        } catch (ReglaNegocioException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/bitacora";
    }

    /** Los parámetros de la URL traen el orden y los filtros que se eligieron con las flechitas de cada columna. */
    @GetMapping("/bitacora")
    public String bitacora(@RequestParam Map<String, String> parametros, Model model) {
        Consulta consulta = Consulta.de(parametros);
        model.addAttribute("consulta", consulta);
        model.addAttribute("tabla", accesosBusinessLayer.buscar(consulta, false));
        model.addAttribute("estados", AccesosBusinessLayer.ESTADOS);
        return "caseta/bitacora";
    }

    /** La caseta es la página de inicio: arriba van los contadores del condominio. */
    private String vistaCaseta(Consulta consulta, Model model) {
        var visitantes = visitantesBusinessLayer.obtenerTodos();
        model.addAttribute("visitantes", visitantes);
        // Visitantes con pase QR para hoy: se marcan en la lista y sale un aviso al elegirlos
        model.addAttribute("conPaseHoy", pasesBusinessLayer.visitantesConPaseHoy());
        model.addAttribute("consulta", consulta);
        model.addAttribute("tabla", accesosBusinessLayer.buscar(consulta, true));
        model.addAttribute("totalVisitantes", visitantes.size());
        model.addAttribute("totalViviendas", viviendasBusinessLayer.obtenerTodas().size());
        model.addAttribute("totalResidentes", residentesBusinessLayer.obtenerTodos().size());
        return "caseta/caseta";
    }
}
