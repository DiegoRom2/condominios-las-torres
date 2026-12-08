package mx.unam.aragon.tsp.lastorres.condominios.helpers;

/**
 * Teléfonos de México: en la base se guardan los 10 dígitos y en pantalla se muestran con la lada +52.
 */
public final class Telefonos {

    private Telefonos() {
    }

    /** "5511223344" -> "+52 55 1122 3344". Si no tiene 10 dígitos, se regresa tal cual. */
    public static String conLada(String telefono) {
        if (telefono == null || !telefono.matches("\\d{10}")) {
            return telefono;
        }
        return "+52 " + telefono.substring(0, 2) + " " + telefono.substring(2, 6) + " " + telefono.substring(6);
    }
}
