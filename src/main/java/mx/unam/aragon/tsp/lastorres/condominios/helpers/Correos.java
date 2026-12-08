package mx.unam.aragon.tsp.lastorres.condominios.helpers;

import org.springframework.web.util.HtmlUtils;

/**
 * Arma el HTML de los correos que envía el sistema.
 */
public final class Correos {

    private Correos() {
    }

    /**
     * Escapa un texto escrito por un usuario antes de meterlo al HTML del correo,
     * para que nadie pueda inyectar etiquetas o enlaces falsos.
     */
    public static String seguro(String texto) {
        return texto == null ? "" : HtmlUtils.htmlEscape(texto);
    }

    /** Letra de todo el correo, escrita en cada elemento por si la bandeja de correo impone la suya. */
    private static final String LETRA = "font-family:Arial,Helvetica,sans-serif;";

    /** Espacio fijo de cada párrafo: algunas bandejas (por ejemplo, de correos temporales) les quitan el margen. */
    private static final String PARRAFO = LETRA + "margin:0 0 12px;line-height:1.5;";

    /**
     * Plantilla común: encabezado con el nombre del condominio y el contenido (ya escapado).
     * A cada párrafo del contenido se le escriben su letra y su espacio, para que se vea igual en cualquier bandeja.
     */
    public static String plantilla(String titulo, String contenidoHtml) {
        // Primero los párrafos que ya traen estilo (su estilo va después, así que gana) y luego los que no traen
        String contenido = contenidoHtml
                .replace("<p style=\"", "<p style=\"" + PARRAFO)
                .replace("<p>", "<p style=\"" + PARRAFO + "\">");
        return """
                <div style="%smax-width:560px;margin:auto;color:#1c2733">
                  <div style="background:#1f4e79;color:#fff;padding:16px 24px;border-radius:10px 10px 0 0">
                    <strong style="%sfont-size:18px">Condominio Las Torres</strong>
                  </div>
                  <div style="border:1px solid #dbe1e8;border-top:none;padding:24px;border-radius:0 0 10px 10px">
                    <h2 style="%smargin:0 0 16px;font-size:20px;font-weight:bold">%s</h2>
                    %s
                    <p style="%scolor:#5d6b7a;font-size:12px;margin:32px 0 0">
                      Este es un mensaje automático del sistema de control de acceso. No respondas a este correo.
                    </p>
                  </div>
                </div>
                """.formatted(LETRA, LETRA, LETRA, seguro(titulo), contenido, LETRA);
    }

    /**
     * Botón de un correo. Es un enlace con display:inline-block para que ocupe su propio espacio
     * y nunca se encime en el texto de arriba o de abajo.
     */
    public static String boton(String enlace, String texto) {
        return """
                <p style="%smargin:20px 0"><a href="%s" style="%sdisplay:inline-block;background:#1f4e79;color:#ffffff;\
                padding:10px 18px;border-radius:8px;text-decoration:none;font-weight:bold">%s</a></p>"""
                .formatted(LETRA, seguro(enlace), LETRA, seguro(texto));
    }
}
