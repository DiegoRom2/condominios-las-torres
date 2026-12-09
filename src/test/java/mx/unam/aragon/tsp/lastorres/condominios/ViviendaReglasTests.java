package mx.unam.aragon.tsp.lastorres.condominios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import mx.unam.aragon.tsp.lastorres.condominios.dtos.ViviendaDtoIn;

/**
 * Datos de una vivienda (formulario y API): torre de una letra, número interior de máximo 3 cifras
 * y piso de un solo número del 1 al 9.
 */
class ViviendaReglasTests {

    private final Validator validador = Validation.buildDefaultValidatorFactory().getValidator();

    private List<String> errores(String torre, String numero, Integer piso) {
        return validador.validate(new ViviendaDtoIn(torre, numero, piso)).stream()
                .map(ConstraintViolation::getMessage)
                .sorted()
                .toList();
    }

    @Test
    void datosValidos() {
        assertTrue(errores("A", "101", 1).isEmpty());
        assertTrue(errores("b", "7", 9).isEmpty(), "la torre en minúscula se acepta (se guarda en mayúscula)");
    }

    @Test
    void elPisoEsUnNumeroDel1Al9() {
        for (Integer piso : new Integer[] { 0, 10, -1 }) {
            assertEquals(List.of("El piso es un número del 1 al 9"), errores("A", "101", piso), "piso " + piso);
        }
        assertEquals(List.of("El piso es obligatorio"), errores("A", "101", null));
    }

    @Test
    void torreDeUnaLetraYNumeroDeMaximo3Cifras() {
        assertEquals(List.of("La torre es una sola letra, de la A a la Z"), errores("AB", "101", 1));
        assertEquals(List.of("El número de departamento lleva solo números, máximo 3"), errores("A", "1010", 1));
    }
}
