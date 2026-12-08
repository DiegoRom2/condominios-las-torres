package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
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
 */
public final class Consulta {

    public static final String ORDEN = "orden";
    public static final String DIRECCION = "dir";
    public static final String DESCENDENTE = "desc";

    /** Solo los parámetros con valor, sin espacios de más y en el orden en que llegaron. */
    private final Map<String, String> parametros;

    private Consulta(Map<String, String> parametros) {
        this.parametros = parametros;
    }

    /** Arma la consulta con los parámetros de la URL (@RequestParam Map). */
    public static Consulta de(Map<String, String> parametrosUrl) {
        Map<String, String> limpios = new LinkedHashMap<>();
        if (parametrosUrl != null) {
            parametrosUrl.forEach((clave, valor) -> {
                if (valor != null && !valor.isBlank() && !clave.startsWith("_")) {
                    limpios.put(clave, valor.trim());
                }
            });
        }
        return new Consulta(limpios);
    }

    public static Consulta vacia() {
        return new Consulta(new LinkedHashMap<>());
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
        return Arrays.stream(claves).anyMatch(filtros()::containsKey);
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
        Map<String, String> nuevos = new LinkedHashMap<>(parametros);
        nuevos.put(ORDEN, clave);
        nuevos.put(DIRECCION, direccion);
        return url(nuevos);
    }

    /** "?..." sin el filtro de estas claves y conservando lo demás (enlace "Quitar" dentro de la flechita de una columna). */
    public String sin(String... claves) {
        Map<String, String> nuevos = new LinkedHashMap<>(parametros);
        Arrays.stream(claves).forEach(nuevos::remove);
        return url(nuevos);
    }

    /**
     * Botón "Quitar filtros": un solo botón que quita todo, los filtros y el orden,
     * y la tabla regresa a como se ve al entrar a la página.
     */
    public String sinFiltros() {
        return url(Map.of());
    }

    /** "?..." con todo (para los botones de exportar); "" si no hay nada. */
    public String getQuery() {
        return parametros.isEmpty() ? "" : url(parametros);
    }

    /** Parámetros que el formulario de una columna debe conservar como campos ocultos. */
    public Map<String, String> otros(String... excepto) {
        Set<String> fuera = Set.of(excepto);
        return parametros.entrySet().stream()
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
