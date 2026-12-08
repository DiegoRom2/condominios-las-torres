package mx.unam.aragon.tsp.lastorres.condominios.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class VisitanteDtoIn {

    @NotBlank(message = "El nombre es obligatorio")
    @Size(max = 60, message = "El nombre no puede tener más de 60 caracteres")
    private String nombre;

    @NotBlank(message = "El apellido paterno es obligatorio")
    @Size(max = 40, message = "El apellido paterno no puede tener más de 40 caracteres")
    private String apellidoPaterno;

    /** Opcional: hay quien solo tiene un apellido. */
    @Size(max = 40, message = "El apellido materno no puede tener más de 40 caracteres")
    private String apellidoMaterno;

    @Size(max = 10, message = "Las placas no pueden tener más de 10 caracteres")
    private String placas;

    @NotNull(message = "Elige al residente que registra al visitante")
    private Integer residenteId;
}
