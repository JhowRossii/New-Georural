package br.com.fatec.georural.dto.request;

import br.com.fatec.georural.entity.FormatoApi;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TesteApiRequest(

        @NotBlank(message = "informe o endereco")
        @Size(max = 500, message = "use no maximo 500 caracteres")
        String endpoint,

        // O formato declarado serve para comparar com o que o endereco
        // devolve de verdade. E assim que se pega o endereco errado que
        // responde 200 com uma pagina de erro em HTML.
        @NotNull(message = "informe o formato esperado")
        FormatoApi formato) {
}
