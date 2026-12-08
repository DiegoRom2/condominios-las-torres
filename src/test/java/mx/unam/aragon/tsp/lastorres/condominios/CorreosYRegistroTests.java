package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.RegistroDtoIn;
import mx.unam.aragon.tsp.lastorres.condominios.helpers.Correos;

/**
 * Correos que se ven bien en cualquier bandeja y el largo de la contraseña del registro (8 a 12).
 */
class CorreosYRegistroTests {

    private final Validator validador = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void elBotonDelCorreoOcupaSuPropioEspacioYEscapaElEnlace() {
        String boton = Correos.boton("https://ejemplo.com/activar?t=1&x=2", "Activar mi cuenta");
        assertTrue(boton.contains("display:inline-block"));
        assertTrue(boton.contains("href=\"https://ejemplo.com/activar?t=1&amp;x=2\""));
    }

    @Test
    void cadaParrafoDelCorreoLlevaSuEspacioYSuLetra() {
        String html = Correos.plantilla("Hola", "<p>Uno</p><p style=\"color:red\">Dos</p>");
        assertFalse(html.contains("<p>"), "ningún párrafo debe quedar sin estilo");
        assertTrue(html.contains("margin:0 0 12px;line-height:1.5;\">Uno"));
        // El estilo propio del párrafo va al final, así que gana
        assertTrue(html.contains("margin:0 0 12px;line-height:1.5;color:red\">Dos"));
        assertTrue(html.contains("<h2 style=\"font-family:Arial"));
    }

    @Test
    void laContrasenaDelRegistroVaDe8A12Caracteres() {
        assertTrue(errorEnContrasena("Corta12"), "7 caracteres: muy corta");
        assertFalse(errorEnContrasena("Segura12"), "8 caracteres sí");
        assertFalse(errorEnContrasena("Segura123456"), "12 caracteres sí");
        assertTrue(errorEnContrasena("Larga1234567X"), "13 caracteres: muy larga");
    }

    private boolean errorEnContrasena(String contrasena) {
        RegistroDtoIn dto = new RegistroDtoIn();
        dto.setContrasena(contrasena);
        return validador.validateProperty(dto, "contrasena").stream()
                .anyMatch(v -> v.getMessage().equals("La contraseña debe tener entre 8 y 12 caracteres"));
    }
}
