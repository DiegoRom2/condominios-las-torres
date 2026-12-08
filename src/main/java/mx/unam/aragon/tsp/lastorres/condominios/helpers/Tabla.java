package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import java.text.Collator;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * Ordena y filtra los renglones de una tabla según lo que la persona eligió con las flechitas.
 *
 * Cada tabla declara sus columnas, por ejemplo (bitácora):
 *
 *     new Tabla<AccesoDto>()
 *         .texto("visitante", "Visitante", AccesoDto::getVisitante)
 *         .torre("torre", AccesoDto::getTorre, viviendas::existeTorre)
 *         .fecha("entrada", "Fecha de entrada", AccesoDto::getFechaEntrada)
 *
 * y luego aplicar(lista, consulta) regresa los renglones filtrados y ordenados.
 *
 * El filtrado y el orden se hacen en Java (con streams) sobre la lista que ya trae la capa de negocio:
 * para el tamaño de un condominio (cientos o pocos miles de registros) es rápido y sencillo.
 *
 * Datos inválidos ("Ingresa un dato válido"): solo cuando el dato no puede existir, como una torre
 * que no hay, un piso con letras o una fecha futura. Si el dato es válido pero no hay coincidencias,
 * la tabla simplemente sale vacía ("Sin resultados").
 */
public final class Tabla<T> {

    public static final ZoneId ZONA_HORARIA = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter FORMATO_DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Compara textos en español sin distinguir mayúsculas ni acentos ("Álvarez" junto a "Alvarez"). */
    private static final Collator ESPANOL = crearCollator();

    /** Sufijos de las claves del rango de horas: entradaDesde, entradaHasta. */
    public static final String DESDE = "Desde";
    public static final String HASTA = "Hasta";
    /** Sufijo de la clave para ordenar por hora: entradaHora. */
    public static final String HORA = "Hora";

    private final Map<String, Columna<T>> columnas = new LinkedHashMap<>();

    /** Columnas de fecha que también se filtran por un rango de horas (clave de la fecha → fecha y hora del renglón). */
    private final Map<String, Function<T, LocalDateTime>> horas = new LinkedHashMap<>();

    /** Columnas de fecha que aceptan días futuros (por ejemplo, el día de un pase). */
    private final Set<String> futuras = new HashSet<>();

    /** Una columna: cómo se ordena y, si tiene, cómo se filtra y cómo se valida el filtro. */
    private record Columna<T>(String titulo, Comparator<T> orden, BiPredicate<T, String> filtro,
            Function<String, String> validar, Function<String, String> mostrar) {
    }

    // ------------------------------------------------------------------ tipos de columna

    /** Texto libre: ordena alfabéticamente y filtra por "contiene" (sin importar mayúsculas ni acentos). */
    public Tabla<T> texto(String clave, String titulo, Function<T, String> valor) {
        return agregar(clave, titulo, porTexto(valor),
                (fila, buscado) -> normalizar(valor.apply(fila)).contains(normalizar(buscado)), dato -> null);
    }

    /** Solo se ordena, sin filtro (por ejemplo, el motivo de la visita). */
    public Tabla<T> soloOrden(String clave, String titulo, Function<T, String> valor) {
        return agregar(clave, titulo, porTexto(valor), null, null);
    }

    /**
     * Casilla "Solo sin ...": deja los renglones donde ese dato está vacío (por ejemplo, sin apellido materno
     * o sin placas). En la URL viaja como clave=1.
     */
    public Tabla<T> sinDato(String clave, String titulo, Function<T, String> valor) {
        columnas.put(clave, new Columna<>(titulo, null,
                (fila, marcada) -> valor.apply(fila) == null || valor.apply(fila).isBlank(),
                dato -> null, dato -> null));
        return this;
    }

    /** Lista de opciones (por ejemplo, el estado de un pase): se elige una y debe coincidir exacta. */
    public Tabla<T> lista(String clave, String titulo, Function<T, String> valor, List<String> opciones) {
        return agregar(clave, titulo, porTexto(valor),
                (fila, elegida) -> normalizar(valor.apply(fila)).equals(normalizar(elegida)),
                elegida -> opciones.stream().anyMatch(o -> normalizar(o).equals(normalizar(elegida)))
                        ? null : "Elige una opción de la lista.");
    }

    /**
     * Torre: una sola letra (A-Z), se escribe a mano y debe coincidir exacta;
     * si esa torre no existe, el dato es inválido.
     */
    public Tabla<T> torre(String clave, Function<T, String> valor, Predicate<String> existe) {
        return agregar(clave, "Torre", porTexto(valor),
                (fila, buscada) -> normalizar(valor.apply(fila)).equals(normalizar(buscada)),
                buscada -> !buscada.trim().matches("[A-Za-z]") ? "La torre es una sola letra, de la A a la Z."
                        : existe.test(buscada.trim()) ? null : "No existe la torre «" + buscada.trim().toUpperCase(Locale.ROOT) + "».");
    }

    /**
     * Número interior: ordena como número ("2" antes que "10") y filtra por "contiene".
     * Si ninguna vivienda tiene un número así (por ejemplo "abc" o "999"), el dato es inválido.
     */
    public Tabla<T> numeroInterior(String clave, Function<T, String> numero, Predicate<String> existe) {
        return agregar(clave, "Número interior", porNumero(numero),
                (fila, buscado) -> normalizar(numero.apply(fila)).contains(normalizar(buscado)),
                buscado -> !buscado.trim().matches("\\d{1,3}") ? "El número interior lleva solo números, máximo 3."
                        : existe.test(buscado.trim()) ? null : "No hay ningún número interior con «" + buscado.trim() + "».");
    }

    /**
     * Piso: ordena y filtra por un piso exacto. Es inválido si no es un número
     * o si no hay ninguna vivienda en ese piso.
     */
    public Tabla<T> piso(String clave, Function<T, Integer> piso, IntPredicate existe) {
        agregar(clave, "Piso", Comparator.comparing(piso, Comparator.nullsLast(Comparator.naturalOrder())),
                (fila, buscado) -> piso.apply(fila) != null && piso.apply(fila) == Integer.parseInt(buscado.trim()),
                buscado -> validarPiso(buscado, existe));
        return this;
    }

    /** Fecha: ordena por fecha y hora, y filtra por un día exacto (yyyy-MM-dd, como lo manda un <input type="date">). */
    public Tabla<T> fecha(String clave, String titulo, Function<T, LocalDateTime> valor) {
        agregar(clave, titulo, Comparator.comparing(valor, Comparator.nullsLast(Comparator.naturalOrder())),
                (fila, dia) -> valor.apply(fila) != null && valor.apply(fila).toLocalDate().equals(LocalDate.parse(dia)),
                dato -> validarDia(dato, futuras.contains(clave)));
        // En el encabezado de los reportes, la fecha se muestra como dd/MM/yyyy
        Columna<T> columna = columnas.get(clave);
        columnas.put(clave, new Columna<>(columna.titulo(), columna.orden(), columna.filtro(), columna.validar(), Tabla::dia));
        return this;
    }

    /** Como fecha(), pero acepta días futuros (un pase puede ser para mañana). */
    public Tabla<T> fechaFutura(String clave, String titulo, Function<T, LocalDateTime> valor) {
        futuras.add(clave);
        return fecha(clave, titulo, valor);
    }

    /**
     * Agrega a una columna de fecha (ya declarada) el filtro por rango de horas: claveDesde y claveHasta,
     * de 0 a 23. El rango es del día elegido en la misma columna (si no se eligió, el de hoy); "Hasta 14"
     * incluye hasta las 14:59. Si "Hasta" es menor que "Desde", el rango cruza la medianoche
     * (22 a 2 = de las 22:00 del día elegido a las 02:59 del día siguiente).
     * También agrega claveHora para ordenar por hora, que toma en cuenta el día (fecha y hora juntas).
     */
    public Tabla<T> conHoras(String claveFecha, String tituloOrden, Function<T, LocalDateTime> valor) {
        horas.put(claveFecha, valor);
        return agregar(claveFecha + HORA, tituloOrden, Comparator.comparing(valor, Comparator.nullsLast(Comparator.naturalOrder())),
                null, null);
    }

    /** Teléfono: se filtra por dígitos, aunque escriban "+52" o espacios. */
    public Tabla<T> telefono(String clave, Function<T, String> valor) {
        return agregar(clave, "Teléfono", porTexto(valor),
                (fila, buscado) -> valor.apply(fila) != null && valor.apply(fila).contains(soloDigitos(buscado)),
                dato -> dato.matches("[+\\d\\s()-]+") && !soloDigitos(dato).isEmpty()
                        ? null : "El teléfono solo lleva números.");
    }

    // ------------------------------------------------------------------ aplicar

    /**
     * Filtra y ordena. Si no se eligió orden, se conserva el de la lista (el que da la capa de negocio).
     *
     * @return los renglones, cuántos había antes de filtrar y los mensajes de datos inválidos
     */
    public Resultado<T> aplicar(List<T> filas, Consulta consulta) {
        List<String> invalidos = new ArrayList<>();
        List<T> resultado = new ArrayList<>(filas);

        // Primero los rangos de horas: incluyen el día de su columna, que ya no se filtra aparte
        Set<String> conRango = new HashSet<>();
        horas.forEach((clave, valor) -> {
            String desde = consulta.get(clave + DESDE);
            String hasta = consulta.get(clave + HASTA);
            if (desde == null && hasta == null) {
                return;
            }
            conRango.add(clave);
            String error = validarRango(consulta.get(clave), desde, hasta, futuras.contains(clave));
            if (error != null) {
                invalidos.add(error);
                resultado.clear();
                return;
            }
            LocalDateTime[] ventana = ventana(consulta.get(clave), desde, hasta);
            resultado.removeIf(fila -> valor.apply(fila) == null
                    || valor.apply(fila).isBefore(ventana[0]) || valor.apply(fila).isAfter(ventana[1]));
        });

        consulta.filtros().forEach((clave, valor) -> {
            if (conRango.contains(clave)) {
                return;
            }
            Columna<T> columna = columnas.get(clave);
            if (columna == null || columna.filtro() == null) {
                return; // parámetro que no es de esta tabla: se ignora
            }
            String error = columna.validar().apply(valor);
            if (error != null) {
                invalidos.add(error);
                resultado.clear(); // un dato que no puede existir no tiene resultados
                return;
            }
            resultado.removeIf(fila -> !columna.filtro().test(fila, valor));
        });

        Columna<T> orden = consulta.getOrden() == null ? null : columnas.get(consulta.getOrden());
        if (orden != null && orden.orden() != null) {
            // List.sort es estable: lo que empata conserva el orden que traía
            resultado.sort(consulta.isDescendente() ? orden.orden().reversed() : orden.orden());
        }
        return new Resultado<>(resultado, filas.size(), invalidos, describir(consulta));
    }

    /**
     * Texto para el encabezado de los reportes, por ejemplo "Torre: A · Piso: 1 · Orden: Visitante (descendente)".
     * Los filtros salen en el orden de las columnas, sin importar el orden en que vengan en la URL.
     */
    private String describir(Consulta consulta) {
        List<String> partes = new ArrayList<>();
        columnas.forEach((clave, columna) -> {
            String valor = consulta.get(clave);
            boolean rango = horas.containsKey(clave) && (consulta.get(clave + DESDE) != null || consulta.get(clave + HASTA) != null);
            if (rango) {
                String desde = consulta.get(clave + DESDE);
                String hasta = consulta.get(clave + HASTA);
                if (validarRango(valor, desde, hasta, futuras.contains(clave)) == null) {
                    partes.add(columna.titulo() + ": " + describirRango(valor, desde, hasta));
                }
            } else if (valor != null && columna.filtro() != null) {
                String mostrado = columna.mostrar().apply(valor);
                partes.add(mostrado == null ? columna.titulo() : columna.titulo() + ": " + mostrado);
            }
        });
        Columna<T> orden = consulta.getOrden() == null ? null : columnas.get(consulta.getOrden());
        if (orden != null && orden.orden() != null) {
            partes.add("Orden: " + orden.titulo() + (consulta.isDescendente() ? " (descendente)" : " (ascendente)"));
        }
        return String.join(" · ", partes);
    }

    // ------------------------------------------------------------------ apoyo

    private Tabla<T> agregar(String clave, String titulo, Comparator<T> orden, BiPredicate<T, String> filtro,
            Function<String, String> validar) {
        columnas.put(clave, new Columna<>(titulo, orden, filtro, validar, Function.identity()));
        return this;
    }

    private static <T> Comparator<T> porTexto(Function<T, String> valor) {
        return Comparator.comparing(fila -> valor.apply(fila) == null ? "" : valor.apply(fila), ESPANOL);
    }

    /** "2" < "10" < "101"; si alguno no es número (por ejemplo "101A"), se compara como texto. */
    private static <T> Comparator<T> porNumero(Function<T, String> valor) {
        return (a, b) -> {
            String x = valor.apply(a) == null ? "" : valor.apply(a);
            String y = valor.apply(b) == null ? "" : valor.apply(b);
            if (x.matches("\\d+") && y.matches("\\d+")) {
                return Long.compare(Long.parseLong(x), Long.parseLong(y));
            }
            return ESPANOL.compare(x, y);
        };
    }

    private static String validarPiso(String dato, IntPredicate existe) {
        if (!dato.trim().matches("-?\\d{1,3}")) {
            return "El piso debe ser un número, por ejemplo 2.";
        }
        int piso = Integer.parseInt(dato.trim());
        return existe.test(piso) ? null : "No hay viviendas en el piso " + piso + ".";
    }

    private static String validarDia(String dato, boolean aceptaFuturo) {
        try {
            LocalDate dia = LocalDate.parse(dato);
            return !aceptaFuturo && dia.isAfter(LocalDate.now(ZONA_HORARIA))
                    ? "La fecha " + dia.format(FORMATO_DIA) + " todavía no llega."
                    : null;
        } catch (DateTimeParseException e) {
            return "La fecha no es válida.";
        }
    }

    private static String validarRango(String dia, String desde, String hasta, boolean aceptaFuturo) {
        if (dia != null) {
            String error = validarDia(dia, aceptaFuturo);
            if (error != null) {
                return error;
            }
        }
        for (String hora : new String[] { desde, hasta }) {
            if (hora != null && (!hora.matches("\\d{1,2}") || Integer.parseInt(hora) > 23)) {
                return "La hora debe ir de 00:00 a 23:00.";
            }
        }
        return null;
    }

    /** [inicio, fin] del rango: del día elegido (o de hoy), "Hasta" incluye toda esa hora y puede pasar al día siguiente. */
    private static LocalDateTime[] ventana(String dia, String desde, String hasta) {
        LocalDate fecha = dia == null ? LocalDate.now(ZONA_HORARIA) : LocalDate.parse(dia);
        int inicio = desde == null ? 0 : Integer.parseInt(desde);
        int fin = hasta == null ? 23 : Integer.parseInt(hasta);
        LocalDate diaFin = fin >= inicio ? fecha : fecha.plusDays(1);
        return new LocalDateTime[] { fecha.atTime(inicio, 0), diaFin.atTime(fin, 59, 59) };
    }

    private static String describirRango(String dia, String desde, String hasta) {
        LocalDate fecha = dia == null ? LocalDate.now(ZONA_HORARIA) : LocalDate.parse(dia);
        int inicio = desde == null ? 0 : Integer.parseInt(desde);
        int fin = hasta == null ? 23 : Integer.parseInt(hasta);
        return fecha.format(FORMATO_DIA) + String.format(" de %02d:00 a %02d:59", inicio, fin)
                + (fin < inicio ? " del día siguiente" : "");
    }

    private static String dia(String iso) {
        try {
            return LocalDate.parse(iso).format(FORMATO_DIA);
        } catch (DateTimeParseException e) {
            return iso;
        }
    }

    /** Minúsculas y sin acentos, para comparar "Álvarez" con "alvarez". */
    private static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    private static String soloDigitos(String texto) {
        String digitos = texto.replaceAll("\\D", "");
        // Si escribieron la lada (+52), se quita: en la base el teléfono se guarda con 10 dígitos
        return texto.trim().startsWith("+52") && digitos.length() > 2 ? digitos.substring(2) : digitos;
    }

    private static Collator crearCollator() {
        Collator collator = Collator.getInstance(Locale.of("es", "MX"));
        collator.setStrength(Collator.PRIMARY);
        return collator;
    }
}
