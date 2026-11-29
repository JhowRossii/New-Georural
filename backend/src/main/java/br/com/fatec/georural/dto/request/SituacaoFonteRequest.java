package br.com.fatec.georural.dto.request;

import jakarta.validation.constraints.NotNull;

public record SituacaoFonteRequest(

        @NotNull(message = "informe se a fonte fica ativa")
        Boolean ativa) {
}
