package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.AccesosBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.businessLayer.CuentasBusinessLayer;
import mx.unam.aragon.tsp.lastorres.condominios.core.services.INotificacionService;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.AccesoDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.entities.ResidenteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.UsuarioEntity;
import mx.unam.aragon.tsp.lastorres.condominios.entities.VisitanteEntity;
import mx.unam.aragon.tsp.lastorres.condominios.exceptions.ReglaNegocioException;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Correos;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IResidenteRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IUsuarioRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IVisitanteRepository;
import mx.unam.aragon.tsp.lastorres.condominios.repositories.IViviendaRepository;

/**
 * Aviso por correo al residente cuando la caseta registra la entrada de su visitante.
 * Cada prueba usa un residente con su propio correo, para que los avisos de una no se mezclen con otra.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:avisos_test;DB_CLOSE_DELAY=-1")
class AvisoLlegadaTests {

    /** El correo sale en otro hilo: se le da tiempo de llegar. */
    private static final int ESPERA_MS = 5000;
    /** Para comprobar que algo NO pasó: se espera un rato y se revisa. */
    private static final int ESPERA_NADA_MS = 1500;

    @MockitoBean
    private INotificacionService notificacionService;

    @Autowired
    private AccesosBusinessLayer accesosBusinessLayer;

    @Autowired
    private CuentasBusinessLayer cuentasBusinessLayer;

    @Autowired
    private IViviendaRepository viviendaRepository;

    @Autowired
    private IResidenteRepository residenteRepository;

    @Autowired
    private IVisitanteRepository visitanteRepository;

    @Autowired
    private IUsuarioRepository usuarioRepository;

    @Test
    void alRegistrarLaEntradaSeAvisaAlResidenteConNombreHoraYMotivo() {
        ResidenteEntity residente = residenteConCuenta("avisa1", true, true);
        VisitanteEntity visitante = visitante("Ana", "Torres Díaz", residente);

        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "Entrega de paquete"));

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(notificacionService, timeout(ESPERA_MS)).enviarCorreo(eq(residente.getCorreo()), eq("Laura"),
                eq("Llegó tu visita: Ana Torres Díaz"), html.capture());
        // Correos.seguro() también convierte los acentos en entidades HTML (í -> &iacute;)
        assertTrue(html.getValue().contains(Correos.seguro("Ana Torres Díaz")));
        assertTrue(html.getValue().contains("Entrega de paquete"));
        assertTrue(html.getValue().matches("(?s).*\\d{2}/\\d{2}/\\d{4} a las \\d{2}:\\d{2}.*"), "debe traer la hora");
    }

    @Test
    void elCorreoSeMandaEnOtroHilo() {
        ResidenteEntity residente = residenteConCuenta("avisa2", true, true);
        VisitanteEntity visitante = visitante("Jorge", "Ramírez", residente);
        AtomicReference<String> hiloDelCorreo = new AtomicReference<>();
        doAnswer(invocacion -> {
            hiloDelCorreo.set(Thread.currentThread().getName());
            return true;
        }).when(notificacionService).enviarCorreo(eq(residente.getCorreo()), anyString(), anyString(), anyString());

        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "Visita"));

        verify(notificacionService, timeout(ESPERA_MS)).enviarCorreo(eq(residente.getCorreo()), anyString(), anyString(), anyString());
        assertNotEquals(Thread.currentThread().getName(), hiloDelCorreo.get());
    }

    @Test
    void elTextoDelUsuarioSeEscapaEnElCorreo() {
        ResidenteEntity residente = residenteConCuenta("avisa3", true, true);
        VisitanteEntity visitante = visitante("<b>Ana</b>", "<a href=\"http://malo\">x</a>", residente);

        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "<script>alert(1)</script>"));

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(notificacionService, timeout(ESPERA_MS)).enviarCorreo(eq(residente.getCorreo()), anyString(), anyString(), html.capture());
        assertFalse(html.getValue().contains("<b>Ana</b>"));
        assertFalse(html.getValue().contains("<script>"));
        assertFalse(html.getValue().contains("href=\"http://malo\""));
        assertTrue(html.getValue().contains("&lt;b&gt;Ana&lt;/b&gt;"));
        assertTrue(html.getValue().contains("&lt;script&gt;"));
    }

    @Test
    void conLosAvisosApagadosNoSeMandaNada() {
        ResidenteEntity residente = residenteConCuenta("avisa4", true, false);
        VisitanteEntity visitante = visitante("Ana", "López", residente);

        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "Visita"));

        verify(notificacionService, after(ESPERA_NADA_MS).never()).enviarCorreo(eq(residente.getCorreo()), anyString(), anyString(), anyString());
    }

    @Test
    void elResidentePuedeApagarLosAvisosDesdeMiCuenta() {
        ResidenteEntity residente = residenteConCuenta("avisa5", true, true);
        VisitanteEntity visitante = visitante("Ana", "Pérez", residente);

        cuentasBusinessLayer.cambiarAvisos("avisa5", false);
        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "Visita"));

        verify(notificacionService, after(ESPERA_NADA_MS).never()).enviarCorreo(eq(residente.getCorreo()), anyString(), anyString(), anyString());
    }

    @Test
    void aUnResidenteSinCuentaNoSeLeAvisa() {
        ResidenteEntity residente = residente("sincuenta@ejemplo.com");
        VisitanteEntity visitante = visitante("Ana", "Ruiz", residente);

        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "Visita"));

        verify(notificacionService, after(ESPERA_NADA_MS).never()).enviarCorreo(eq(residente.getCorreo()), anyString(), anyString(), anyString());
    }

    @Test
    void aUnaCuentaSinActivarNoSeLeAvisa() {
        ResidenteEntity residente = residenteConCuenta("avisa6", false, true);
        VisitanteEntity visitante = visitante("Ana", "Soto", residente);

        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "Visita"));

        verify(notificacionService, after(ESPERA_NADA_MS).never()).enviarCorreo(eq(residente.getCorreo()), anyString(), anyString(), anyString());
    }

    @Test
    void siLaEntradaNoSeGuardaNoSeAvisa() {
        ResidenteEntity residente = residenteConCuenta("avisa7", true, true);
        VisitanteEntity visitante = visitante("Ana", "Vega", residente);

        accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "Primera visita"));
        // Ya está dentro: la segunda entrada se rechaza y la transacción se deshace
        assertThrows(ReglaNegocioException.class,
                () -> accesosBusinessLayer.registrarEntrada(new AccesoDtoIn(visitante.getId(), "Segunda visita")));

        verify(notificacionService, after(ESPERA_NADA_MS).times(1)).enviarCorreo(eq(residente.getCorreo()), anyString(), anyString(), anyString());
    }

    @Test
    void losResidentesNoPuedenCambiarAvisosDeOtrosRoles() {
        assertThrows(ReglaNegocioException.class, () -> cuentasBusinessLayer.cambiarAvisos("admin", false));
    }

    // ------------------------------------------------------------------

    private ResidenteEntity residente(String correo) {
        return residenteRepository.save(new ResidenteEntity("Laura", "Hernández", "", correo, "5511223344",
                viviendaRepository.findAll().get(0)));
    }

    private ResidenteEntity residenteConCuenta(String usuario, boolean verificada, boolean avisos) {
        ResidenteEntity residente = residente(usuario + "@ejemplo.com");
        UsuarioEntity cuenta = new UsuarioEntity(usuario, "{noop}no-se-usa", "Laura Hernández", "RESIDENTE");
        cuenta.setResidente(residente);
        cuenta.setCorreoVerificado(verificada);
        cuenta.setAvisosLlegada(avisos);
        usuarioRepository.save(cuenta);
        return residente;
    }

    private VisitanteEntity visitante(String nombre, String apellidoPaterno, ResidenteEntity residente) {
        return visitanteRepository.save(new VisitanteEntity(nombre, apellidoPaterno, "", "", residente));
    }
}
