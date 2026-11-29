package br.com.fatec.georural.dto.request;

import br.com.fatec.georural.entity.Esfera;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Os limites repetem os das colunas na V003 de proposito: sem eles o
// texto grande demais so falha no Oracle, como ORA-12899, depois de
// atravessar a aplicacao inteira.
public record FonteRequest(

        @NotBlank(message = "informe o nome da fonte")
        @Size(max = 120, message = "use no maximo 120 caracteres")
        String nome,

        @NotBlank(message = "informe a sigla")
        @Size(max = 20, message = "use no maximo 20 caracteres")
        String sigla,

        @NotNull(message = "informe a esfera")
        Esfera esfera,

        @Size(max = 500, message = "use no maximo 500 caracteres")
        String url) {
}
