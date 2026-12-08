package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Lo que la persona eligió en una tabla: por qué columna ordenar, en qué dirección y qué filtros puso.
 * Viaja en la URL, por ejemplo /bitacora?orden=visitante&dir=desc&torre=A&piso=1, así que:
 * - se puede recargar la página o compartir el enlace sin perder el orden ni los filtros;
 * - los botones de Exportar PDF/Excel mandan los mismos parámetros y el archivo sale igual que la tabla.
 *
 * Los métodos que regresan "?..." los usa la página para armar los enlaces de las flechitas.
 *
 * Si una página tiene dos tablas (por ejemplo, Solicitudes de cuenta: pendientes y revisadas), cada una usa
 * un prefijo para no mezclar sus filtros: /solicitudes?p-torre=A&r-orden=nombre. Cada consulta lee solo
 * los suyos, pero al armar enlaces conserva los de la otra tabla.
 */
public final class Consulta {

    public static final String ORDEN = "orden";
    public static final String DIRECCION = "dir";
    public static final String DESCENDENTE = "desc";

    /** Todos los parámetros de la URL con valor (de esta tabla y de otras de la misma página). */
    private final Map<String, String> todos;

    /** Prefijo de esta tabla ("" si es la única de la página). */
    private final String prefijo;

    /** Solo los de esta tabla, ya sin el prefijo, sin espacios de más y en el orden en que llegaron. */
    private final Map<String, String> parametros;

    private Consulta(Map<String, String> todos, String prefijo) {
        this.todos = todos;
        this.prefijo = prefijo;
        this.parametros = new LinkedHashMap<>();
        todos.forEach((clave, valor) -> {
            if (clave.startsWith(prefijo)) {
                parametros.put(clave.substring(prefijo.length()), valor);
            }
        });
    }

    /** Arma la consulta con los parámetros de la URL (@RequestParam Map). */
    public static Consulta de(Map<String, String> parametrosUrl) {
        return de(parametrosUrl, "");
    }

    /** Igual, para una de varias tablas de la página: solo lee los parámetros que empiezan con el prefijo. */
    public static Consulta de(Map<String, String> parametrosUrl, String prefijo) {
        Map<String, String> limpios = new LinkedHashMap<>();
        if (parametrosUrl != null) {
            parametrosUrl.forEach((clave, valor) -> {
                if (valor != null && !valor.isBlank() && !clave.startsWith("_")) {
                    limpios.put(clave, valor.trim());
                }
            });
        }
        return new Consulta(limpios, prefijo);
    }

    public static Consulta vacia() {
        return new Consulta(new LinkedHashMap<>(), "");
    }

    /** Nombre del parámetro en la URL (con el prefijo de la tabla), para los campos de las flechitas. */
    public String nombre(String clave) {
        return prefijo + clave;
    }

    /** Valor de un filtro (o del orden); null si no se puso. */
    public String get(String clave) {
        return parametros.get(clave);
    }

    public String getOrden() {
        return parametros.get(ORDEN);
    }

    public boolean isDescendente() {
        return DESCENDENTE.equalsIgnoreCase(parametros.get(DIRECCION));
    }

    /** ¿La tabla está ordenada por esta columna? */
    public boolean ordenadaPor(String clave) {
        return clave.equals(getOrden());
    }

    /** ¿Hay algún filtro puesto (sin contar el orden)? */
    public boolean hayFiltros() {
        return !filtros().isEmpty();
    }

    /** ¿Se eligió algún filtro o algún orden? (para mostrar el botón "Quitar filtros") */
    public boolean hayFiltrosUOrden() {
        return hayFiltros() || getOrden() != null;
    }

    /** ¿Alguna de estas claves tiene filtro? (para marcar la flechita de la columna) */
    public boolean filtradaPor(String... claves) {
        return filtradaPor(List.of(claves));
    }

    public boolean filtradaPor(List<String> claves) {
        return claves.stream().anyMatch(filtros()::containsKey);
    }

    /** Solo los filtros, sin orden ni dirección. */
    public Map<String, String> filtros() {
        Map<String, String> filtros = new LinkedHashMap<>(parametros);
        filtros.remove(ORDEN);
        filtros.remove(DIRECCION);
        return Collections.unmodifiableMap(filtros);
    }

    /** "?..." con los mismos filtros y el orden indicado. */
    public String conOrden(String clave, String direccion) {
        Map<String, String> nuevos = new LinkedHashMap<>(todos);
        nuevos.put(prefijo + ORDEN, clave);
        nuevos.put(prefijo + DIRECCION, direccion);
        return url(nuevos);
    }

    /** "?..." sin el filtro de estas claves y conservando lo demás (enlace "Quitar" dentro de la flechita de una columna). */
    public String sin(String... claves) {
        return sin(List.of(claves));
    }

    /** Igual que sin(String...), para las listas que arma la página ({'entrada', 'entradaDesde'}). */
    public String sin(List<String> claves) {
        Map<String, String> nuevos = new LinkedHashMap<>(todos);
        claves.forEach(clave -> nuevos.remove(prefijo + clave));
        return url(nuevos);
    }

    /**
     * Botón "Quitar filtros": un solo botón que quita todo, los filtros y el orden,
     * y la tabla regresa a como se ve al entrar a la página. Si hay otra tabla en la página, la suya se queda.
     */
    public String sinFiltros() {
        if (prefijo.isEmpty()) {
            return url(Map.of());
        }
        Map<String, String> nuevos = new LinkedHashMap<>(todos);
        nuevos.keySet().removeIf(clave -> clave.startsWith(prefijo));
        return url(nuevos);
    }

    /** "?..." con todo (para los botones de exportar); "" si no hay nada. */
    public String getQuery() {
        return todos.isEmpty() ? "" : url(todos);
    }

    /** Parámetros que el formulario de una columna debe conservar como campos ocultos (con su nombre completo). */
    public Map<String, String> otros(String... excepto) {
        return otros(List.of(excepto));
    }

    /** Igual que otros(String...), para las listas que arma la página. */
    public Map<String, String> otros(List<String> excepto) {
        Set<String> fuera = excepto.stream().map(clave -> prefijo + clave).collect(Collectors.toSet());
        return todos.entrySet().stream()
                .filter(e -> !fuera.contains(e.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
    }

    private static String url(Map<String, String> valores) {
        if (valores.isEmpty()) {
            return "?";
        }
        return "?" + valores.entrySet().stream()
                .map(e -> codificar(e.getKey()) + "=" + codificar(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    private static String codificar(String texto) {
        return URLEncoder.encode(texto, StandardCharsets.UTF_8);
    }
}
