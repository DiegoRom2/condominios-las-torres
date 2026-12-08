package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.ResidentesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.SolicitudesBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.ViviendasBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.RegistroDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.ResidenteDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ViviendaEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IViviendaRepository;

/**
 * Regla: máximo 2 residentes por vivienda (condominio.maximo-residentes-por-vivienda).
 * Se revisa al crear o cambiar de vivienda a un residente, al solicitar una cuenta y al aprobarla.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:limite_test;DB_CLOSE_DELAY=-1",
        "ADMIN_PASSWORD=admin-test",
        "GUARDIA_PASSWORD=guardia-test"
})
class LimiteResidentesTests {

    private static final AtomicInteger CONTADOR = new AtomicInteger();

    @MockitoBean
    private INotificacionService notificacionService;

    @Autowired
    private ResidentesBusinessLayer residentesBusinessLayer;

    @Autowired
    private SolicitudesBusinessLayer solicitudesBusinessLayer;

    @Autowired
    private ViviendasBusinessLayer viviendasBusinessLayer;

    @Autowired
    private IViviendaRepository viviendaRepository;

    @Test
    void unaViviendaAceptaDosResidentesPeroNoTres() {
        ViviendaEntity vivienda = viviendaNueva();
        residentesBusinessLayer.agregar(residente(vivienda));
        residentesBusinessLayer.agregar(residente(vivienda));

        ReglaNegocioException e = assertThrows(ReglaNegocioException.class,
                () -> residentesBusinessLayer.agregar(residente(vivienda)));
        assertTrue(e.getMessage().contains("ya tiene el máximo de 2 residentes"), e.getMessage());
        assertTrue(viviendasBusinessLayer.idsCompletas().contains(vivienda.getId()), "sale como (completa)");
    }

    @Test
    void noSePuedeMudarAUnResidenteAUnaViviendaLlenaPeroSiEditarloDondeEsta() {
        ViviendaEntity llena = viviendaNueva();
        int primero = residentesBusinessLayer.agregar(residente(llena)).getId();
        residentesBusinessLayer.agregar(residente(llena));
        int deOtraVivienda = residentesBusinessLayer.agregar(residente(viviendaNueva())).getId();

        assertThrows(ReglaNegocioException.class,
                () -> residentesBusinessLayer.actualizar(deOtraVivienda, residente(llena)));
        // Editar a alguien que ya vive en la vivienda llena (por ejemplo, su teléfono) sí se puede
        assertDoesNotThrow(() -> residentesBusinessLayer.actualizar(primero, residente(llena)));
    }

    @Test
    void laSolicitudDeCuentaAUnaViviendaLlenaSeRechazaDesdeElPrincipio() {
        ViviendaEntity llena = viviendaNueva();
        residentesBusinessLayer.agregar(residente(llena));
        residentesBusinessLayer.agregar(residente(llena));

        ReglaNegocioException e = assertThrows(ReglaNegocioException.class, () -> solicitar(llena, correoNuevo()));
        assertTrue(e.getMessage().contains("comunícate con la administración"), e.getMessage());
    }

    @Test
    void quienYaEstaRegistradoEnLaViviendaSiPuedePedirSuCuentaAunqueEsteLlena() {
        ViviendaEntity llena = viviendaNueva();
        String correo = correoNuevo();
        ResidenteDtoIn yaRegistrado = residente(llena);
        yaRegistrado.setCorreo(correo);
        residentesBusinessLayer.agregar(yaRegistrado);
        residentesBusinessLayer.agregar(residente(llena));

        int solicitud = assertDoesNotThrow(() -> solicitar(llena, correo));
        assertDoesNotThrow(() -> solicitudesBusinessLayer.aprobar(solicitud, "admin"), "usa su registro, no ocupa otro lugar");
    }

    @Test
    void siLaViviendaSeLlenaMientrasEsperaRevisionNoSeApruebaLaSolicitud() {
        ViviendaEntity vivienda = viviendaNueva();
        residentesBusinessLayer.agregar(residente(vivienda));
        int solicitud = solicitar(vivienda, correoNuevo());
        residentesBusinessLayer.agregar(residente(vivienda)); // la administración ocupa el último lugar

        assertThrows(ReglaNegocioException.class, () -> solicitudesBusinessLayer.aprobar(solicitud, "admin"));
        assertFalse(viviendasBusinessLayer.tieneCupo(vivienda.getId(), 0));
    }

    // ------------------------------------------------------------------

    private ViviendaEntity viviendaNueva() {
        return viviendaRepository.save(new ViviendaEntity("L", String.valueOf(500 + CONTADOR.incrementAndGet()), 5));
    }

    private ResidenteDtoIn residente(ViviendaEntity vivienda) {
        return new ResidenteDtoIn("Prueba", "Límite", "", correoNuevo(), "5512345678", vivienda.getId());
    }

    private String correoNuevo() {
        return "limite" + CONTADOR.incrementAndGet() + "@ejemplo.com";
    }

    private int solicitar(ViviendaEntity vivienda, String correo) {
        RegistroDtoIn dtoIn = new RegistroDtoIn();
        dtoIn.setNombre("Vecino");
        dtoIn.setApellidoPaterno("Nuevo");
        dtoIn.setCorreo(correo);
        dtoIn.setTelefono("5512345678");
        dtoIn.setViviendaId(vivienda.getId());
        dtoIn.setUsuario("vecino" + CONTADOR.incrementAndGet());
        dtoIn.setContrasena("Vecino1234");
        dtoIn.setConfirmarContrasena("Vecino1234");
        return solicitudesBusinessLayer.registrar(dtoIn, "comprobante.png", ImagenesDePrueba.png(50, 50)).getId();
    }
}
