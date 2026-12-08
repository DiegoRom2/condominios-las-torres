package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import java.util.List;

/**
 * Lo que regresa una tabla después de ordenar y filtrar.
 *
 * @param filas       los renglones que se muestran
 * @param total       cuántos renglones había antes de filtrar (0 = la tabla de verdad está vacía)
 * @param invalidos   mensajes de los filtros con un dato que no puede existir ("Ingresa un dato válido")
 * @param descripcion filtros y orden en texto, para el encabezado de los reportes
 */
public record Resultado<T>(List<T> filas, int total, List<String> invalidos, String descripcion) {

    /** ¿Se filtró y no quedó nada? (para mostrar "Sin resultados") */
    public boolean isSinResultados() {
        return total > 0 && filas.isEmpty();
    }
}
