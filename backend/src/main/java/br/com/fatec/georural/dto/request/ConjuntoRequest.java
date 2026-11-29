package br.com.fatec.georural.dto.request;

import br.com.fatec.georural.entity.Cobertura;
import br.com.fatec.georural.entity.FormaEntrada;
import br.com.fatec.georural.entity.FormatoApi;
import br.com.fatec.georural.entity.Periodicidade;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ConjuntoRequest(

        @NotNull(message = "informe a fonte")
        Long fonteId,

        @NotNull(message = "informe o tipo de camada")
        Long tipoId,

        @NotBlank(message = "informe o nome do conjunto")
        @Size(max = 160, message = "use no maximo 160 caracteres")
        String nome,

        @Size(max = 400, message = "use no maximo 400 caracteres")
        String descricao,

        @NotNull(message = "informe o sistema de referencia")
        @Min(value = 1, message = "codigo EPSG invalido")
        @Max(value = 999999, message = "codigo EPSG invalido")
        Integer srs,

        @NotNull(message = "informe a abrangencia")
        Cobertura cobertura,

        @NotNull(message = "informe a periodicidade")
        Periodicidade periodicidade,

        @NotNull(message = "informe como o dado chega")
        FormaEntrada formaEntrada,

        // A obrigatoriedade destes dois depende da forma de entrada,
        // entao ela e conferida no servico, nao por anotacao.
        @Size(max = 500, message = "use no maximo 500 caracteres")
        String apiEndpoint,

        FormatoApi apiFormato) {
}
