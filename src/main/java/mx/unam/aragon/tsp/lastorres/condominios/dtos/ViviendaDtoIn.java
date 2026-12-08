package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Datos que manda el usuario para crear o actualizar una vivienda.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ViviendaDtoIn {

    /** Una sola letra de la A a la Z; si llega en minúscula, se guarda en mayúscula. */
    @NotBlank(message = "La torre es obligatoria")
    @Pattern(regexp = "\\s*([A-Za-z]\\s*)?", message = "La torre es una sola letra, de la A a la Z")
    private String torre;

    /** Solo números, máximo 3 (por ejemplo 7, 12 o 101). */
    @NotBlank(message = "El número de departamento es obligatorio")
    @Pattern(regexp = "\\s*(\\d{1,3}\\s*)?", message = "El número de departamento lleva solo números, máximo 3")
    private String numero;

    @Min(value = 0, message = "El piso no puede ser negativo")
    @Max(value = 50, message = "El piso no puede ser mayor a 50")
    private int piso;
}
