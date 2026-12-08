package mx.unam.aragon.tsp.lastorres.condominios.helpers;

/**
 * Arma el nombre completo de una persona a partir de sus partes.
 * El apellido materno es opcional (hay quien solo tiene uno).
 */
public final class Nombres {

    private Nombres() {
    }

    /** "Laura" + "Hernández" + "Ruiz" -> "Laura Hernández Ruiz"; sin materno -> "Laura Hernández". */
    public static String completo(String nombre, String apellidoPaterno, String apellidoMaterno) {
        StringBuilder completo = new StringBuilder(limpio(nombre));
        for (String apellido : new String[] { apellidoPaterno, apellidoMaterno }) {
            if (!limpio(apellido).isEmpty()) {
                completo.append(' ').append(limpio(apellido));
            }
        }
        return completo.toString().trim();
    }

    /** Quita espacios de más; null se vuelve "" (para el apellido materno opcional). */
    public static String limpio(String texto) {
        return texto == null ? "" : texto.trim();
    }
}
