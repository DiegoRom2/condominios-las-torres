package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Resultado;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Tabla;

/**
 * Ordenar y filtrar con las flechitas (sin levantar Spring: solo la lógica de Tabla y Consulta).
 */
class TablaTests {

    /** Un renglón de prueba. */
    record Fila(String nombre, String torre, String numero, int piso, String telefono, LocalDateTime entrada) {
    }

    private static final LocalDateTime AYER = LocalDateTime.now(ZoneId.of("America/Mexico_City")).minusDays(1);

    private static final List<Fila> FILAS = List.of(
            new Fila("Óscar", "A", "101", 1, "5511223344", AYER),
            new Fila("ana", "B", "10", 1, "5599887766", AYER.minusDays(3)),
            new Fila("Beto", "A", "2", 0, "5512345678", AYER.minusDays(1)),
            new Fila("Álvaro", "B", "201", 2, "5544332211", AYER));

    private static Resultado<Fila> aplicar(Map<String, String> parametros) {
        return new Tabla<Fila>()
                .texto("nombre", "Nombre", Fila::nombre)
                .torre("torre", Fila::torre, torre -> List.of("A", "B").contains(torre.toUpperCase()))
                .numeroInterior("numero", Fila::numero, numero -> FILAS.stream().anyMatch(f -> f.numero().contains(numero)))
                .piso("piso", Fila::piso, piso -> FILAS.stream().anyMatch(f -> f.piso() == piso))
                .telefono("telefono", Fila::telefono)
                .fecha("entrada", "Entrada", Fila::entrada)
                .aplicar(FILAS, Consulta.de(parametros));
    }

    private static List<String> nombres(Resultado<Fila> resultado) {
        return resultado.filas().stream().map(Fila::nombre).toList();
    }

    @Test
    void ordenaEnEspanolSinImportarAcentosNiMayusculas() {
        assertEquals(List.of("Álvaro", "ana", "Beto", "Óscar"), nombres(aplicar(Map.of("orden", "nombre"))));
        assertEquals(List.of("Óscar", "Beto", "ana", "Álvaro"),
                nombres(aplicar(Map.of("orden", "nombre", "dir", "desc"))));
    }

    @Test
    void elNumeroInteriorSeOrdenaComoNumero() {
        assertEquals(List.of("Beto", "ana", "Óscar", "Álvaro"), nombres(aplicar(Map.of("orden", "numero"))));
    }

    @Test
    void losFiltrosSeCombinan() {
        Resultado<Fila> resultado = aplicar(Map.of("torre", "a", "piso", "1"));
        assertEquals(List.of("Óscar"), nombres(resultado));
        assertTrue(resultado.invalidos().isEmpty());
        assertEquals("Torre: a · Piso: 1", resultado.descripcion());
    }

    @Test
    void elTextoSeBuscaSinAcentos() {
        assertEquals(List.of("Álvaro"), nombres(aplicar(Map.of("nombre", "alva"))));
    }

    @Test
    void laTorreEsUnaSolaLetraQueDebeExistir() {
        // "A1" no es una letra: dato inválido
        Resultado<Fila> resultado = aplicar(Map.of("torre", "A1"));
        assertTrue(resultado.filas().isEmpty());
        assertEquals(List.of("La torre es una sola letra, de la A a la Z."), resultado.invalidos());
        assertTrue(resultado.isSinResultados());
        // "Z" sí es una letra, pero esa torre no existe
        assertEquals(List.of("No existe la torre «Z»."), aplicar(Map.of("torre", "z")).invalidos());
    }

    @Test
    void unDatoValidoSinCoincidenciasNoEsInvalido() {
        Resultado<Fila> resultado = aplicar(Map.of("nombre", "zzz"));
        assertTrue(resultado.isSinResultados());
        assertTrue(resultado.invalidos().isEmpty());
    }

    @Test
    void numeroYPisoQueNoExistenSonDatosInvalidos() {
        assertEquals(List.of("El número interior lleva solo números, máximo 3."), aplicar(Map.of("numero", "abc")).invalidos());
        assertEquals(List.of("El número interior lleva solo números, máximo 3."), aplicar(Map.of("numero", "1010")).invalidos());
        assertEquals(List.of("No hay ningún número interior con «999»."), aplicar(Map.of("numero", "999")).invalidos());
        assertEquals(List.of("No hay viviendas en el piso 9."), aplicar(Map.of("piso", "9")).invalidos());
        // "10" sí existe (está en 10, 101 y 201): no es inválido
        assertTrue(aplicar(Map.of("numero", "10")).invalidos().isEmpty());
    }

    @Test
    void pisoConLetrasYFechasImposiblesSonDatosInvalidos() {
        // El piso es un solo número del 1 al 9
        for (String piso : List.of("dos", "0", "10", "-1", "2a")) {
            assertEquals(List.of("El piso es un número del 1 al 9."), aplicar(Map.of("piso", piso)).invalidos(), piso);
        }
        assertEquals(List.of("La fecha no es válida."), aplicar(Map.of("entrada", "2026-02-30")).invalidos());
        String manana = AYER.toLocalDate().plusDays(2).toString();
        assertTrue(aplicar(Map.of("entrada", manana)).invalidos().get(0).contains("todavía no llega"));
    }

    @Test
    void laFechaFiltraPorDiaExacto() {
        assertEquals(List.of("Óscar", "Álvaro"), nombres(aplicar(Map.of("entrada", AYER.toLocalDate().toString()))));
    }

    @Test
    void elTelefonoSeBuscaConOSinLada() {
        assertEquals(List.of("Óscar"), nombres(aplicar(Map.of("telefono", "+52 55 1122"))));
        assertEquals(List.of("Beto"), nombres(aplicar(Map.of("telefono", "1234"))));
    }

    @Test
    void laConsultaConservaFiltrosYOrdenEnLosEnlaces() {
        Consulta consulta = Consulta.de(Map.of("torre", "A", "orden", "nombre", "dir", "desc", "vacio", " "));
        assertTrue(consulta.hayFiltros());
        assertTrue(consulta.ordenadaPor("nombre"));
        assertTrue(consulta.isDescendente());
        assertFalse(consulta.filtros().containsKey("vacio"));
        assertTrue(consulta.conOrden("numero", "asc").contains("torre=A"));
        // "Quitar" de una columna solo quita ese filtro y conserva el orden
        String sinTorre = consulta.sin("torre");
        assertFalse(sinTorre.contains("torre="));
        assertTrue(sinTorre.contains("orden=nombre") && sinTorre.contains("dir=desc"));
        // "Quitar filtros" quita todo, también el orden
        assertEquals("?", consulta.sinFiltros());
        assertTrue(Consulta.de(Map.of("orden", "nombre")).hayFiltrosUOrden(), "solo con orden también sale el botón");
        assertFalse(Consulta.vacia().hayFiltrosUOrden());
        assertFalse(consulta.otros("torre").containsKey("torre"));
    }
}
