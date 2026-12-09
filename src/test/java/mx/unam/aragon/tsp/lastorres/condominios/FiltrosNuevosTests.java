package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Resultado;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tabla;

/**
 * Filtros nuevos de las flechitas: casillas "Solo sin ...", lista de opciones, días futuros,
 * rango de horas (también cruzando la medianoche) y dos tablas en la misma página.
 * Solo la lógica de Tabla y Consulta, sin levantar Spring.
 */
class FiltrosNuevosTests {

    record Visita(String nombre, String materno, String placas, String estado, LocalDateTime entrada) {
    }

    private static final LocalDate DIA = LocalDate.of(2026, 3, 10);
    private static final LocalDate HOY = LocalDate.now(ZoneId.of("America/Mexico_City"));

    private static final List<Visita> VISITAS = List.of(
            new Visita("Ana", "López", "ABC-123", "Dentro", DIA.atTime(8, 0)),
            new Visita("Beto", "", null, "Salió", DIA.atTime(14, 59)),
            new Visita("Carla", null, "XYZ-9", "Salió", DIA.atTime(15, 0)),
            new Visita("Dani", "Ruiz", "", "Salió", DIA.atTime(22, 30)),
            new Visita("Eva", "Soto", "JKL-1", "Dentro", DIA.plusDays(1).atTime(1, 15)),
            new Visita("Fer", "Mora", "MNO-2", "Dentro", HOY.atTime(0, 30)));

    private static Resultado<Visita> aplicar(Map<String, String> parametros) {
        return new Tabla<Visita>()
                .texto("nombre", "Nombre", Visita::nombre)
                .texto("materno", "Apellido materno", Visita::materno)
                .sinDato("sinMaterno", "Sin apellido materno", Visita::materno)
                .texto("placas", "Placas", Visita::placas)
                .sinDato("sinPlacas", "Sin placas", Visita::placas)
                .lista("estado", "Estado", Visita::estado, List.of("Dentro", "Salió"))
                .fecha("entrada", "Entrada", Visita::entrada)
                .conHoras("entrada", "Hora de entrada", Visita::entrada)
                .aplicar(VISITAS, Consulta.de(parametros));
    }

    private static List<String> nombres(Resultado<Visita> resultado) {
        return resultado.filas().stream().map(Visita::nombre).toList();
    }

    @Test
    void lasCasillasDejanSoloLosQueNoTienenEseDato() {
        assertEquals(List.of("Beto", "Carla"), nombres(aplicar(Map.of("sinMaterno", "1"))));
        assertEquals(List.of("Beto", "Dani"), nombres(aplicar(Map.of("sinPlacas", "1"))));
        assertEquals(List.of("Beto"), nombres(aplicar(Map.of("sinMaterno", "1", "sinPlacas", "1"))));
        assertEquals("Sin apellido materno", aplicar(Map.of("sinMaterno", "1")).descripcion());
    }

    @Test
    void laListaSoloAceptaSusOpciones() {
        assertEquals(List.of("Ana", "Eva", "Fer"), nombres(aplicar(Map.of("estado", "Dentro"))));
        assertEquals(List.of("Elige una opción de la lista."), aplicar(Map.of("estado", "Perdido")).invalidos());
    }

    @Test
    void elRangoDeHorasIncluyeTodaLaHoraDeHasta() {
        Resultado<Visita> resultado = aplicar(Map.of("entrada", DIA.toString(), "entradaDesde", "8", "entradaHasta", "14"));
        // 08:00 y 14:59 entran; 15:00 ya no
        assertEquals(List.of("Ana", "Beto"), nombres(resultado));
        assertEquals("Entrada: 10/03/2026 de 08:00 a 14:59", resultado.descripcion());
    }

    @Test
    void siHastaEsMenorQueDesdeElRangoCruzaLaMedianoche() {
        Resultado<Visita> resultado = aplicar(Map.of("entrada", DIA.toString(), "entradaDesde", "22", "entradaHasta", "2"));
        // 22:30 del día 10 y 01:15 del día 11
        assertEquals(List.of("Dani", "Eva"), nombres(resultado));
        assertEquals("Entrada: 10/03/2026 de 22:00 a 02:59 del día siguiente", resultado.descripcion());
    }

    @Test
    void sinDiaElegidoElRangoEsDeHoy() {
        assertEquals(List.of("Fer"), nombres(aplicar(Map.of("entradaDesde", "0", "entradaHasta", "1"))));
    }

    @Test
    void horasFueraDeRangoSonDatosInvalidos() {
        assertEquals(List.of("La hora debe ir de 00:00 a 23:00."), aplicar(Map.of("entradaDesde", "25")).invalidos());
        assertEquals(List.of("La hora debe ir de 00:00 a 23:00."), aplicar(Map.of("entradaHasta", "x")).invalidos());
    }

    @Test
    void losDatosInvalidosSalenEnElOrdenDeLasColumnas() {
        // Estado va antes que Entrada en la tabla, así que su aviso sale primero en la ventana
        assertEquals(List.of("Elige una opción de la lista.", "La hora debe ir de 00:00 a 23:00."),
                aplicar(Map.of("entradaDesde", "25", "estado", "Perdido")).invalidos());
    }

    @Test
    void ordenarPorHoraTomaEnCuentaElDia() {
        assertEquals(List.of("Fer", "Eva", "Dani", "Carla", "Beto", "Ana"),
                nombres(aplicar(Map.of("orden", "entradaHora", "dir", "desc"))));
        assertEquals("Orden: Hora de entrada (descendente)",
                aplicar(Map.of("orden", "entradaHora", "dir", "desc")).descripcion());
    }

    @Test
    void unaColumnaDeFechaFuturaAceptaDiasQueNoLlegan() {
        String manana = HOY.plusDays(1).toString();
        Tabla<Visita> futura = new Tabla<Visita>().fechaFutura("dia", "Día", Visita::entrada);
        Tabla<Visita> pasada = new Tabla<Visita>().fecha("dia", "Día", Visita::entrada);
        assertTrue(futura.aplicar(VISITAS, Consulta.de(Map.of("dia", manana))).invalidos().isEmpty());
        assertFalse(pasada.aplicar(VISITAS, Consulta.de(Map.of("dia", manana))).invalidos().isEmpty());
    }

    @Test
    void dosTablasEnLaMismaPaginaNoMezclanSusFiltros() {
        Map<String, String> url = Map.of("p-nombre", "ana", "r-orden", "nombre", "r-dir", "desc", "r-estado", "Dentro");
        Consulta pendientes = Consulta.de(url, "p-");
        Consulta revisadas = Consulta.de(url, "r-");

        assertEquals("ana", pendientes.get("nombre"));
        assertEquals(null, pendientes.getOrden());
        assertTrue(revisadas.ordenadaPor("nombre") && revisadas.isDescendente());
        assertEquals(null, revisadas.get("nombre"));
        assertEquals("p-nombre", pendientes.nombre("nombre"));

        // Los enlaces de una tabla conservan los filtros de la otra
        String ordenar = pendientes.conOrden("nombre", "asc");
        assertTrue(ordenar.contains("p-orden=nombre") && ordenar.contains("r-estado=Dentro"), ordenar);
        // "Quitar filtros" de una tabla solo quita los suyos
        String sinFiltros = revisadas.sinFiltros();
        assertTrue(sinFiltros.contains("p-nombre=ana"), sinFiltros);
        assertFalse(sinFiltros.contains("r-"), sinFiltros);
        // "Quitar" de una columna y los campos ocultos del formulario usan el nombre con prefijo
        assertFalse(revisadas.sin("estado").contains("r-estado"));
        assertTrue(revisadas.otros("estado").containsKey("p-nombre"));
        assertFalse(revisadas.otros("estado").containsKey("r-estado"));

        // Cada tabla filtra solo con lo suyo
        assertEquals(List.of("Ana"), nombres(new Tabla<Visita>().texto("nombre", "Nombre", Visita::nombre)
                .aplicar(VISITAS, pendientes)));
        assertEquals(VISITAS.size(), new Tabla<Visita>().texto("nombre", "Nombre", Visita::nombre)
                .aplicar(VISITAS, revisadas).filas().size());
    }
}
