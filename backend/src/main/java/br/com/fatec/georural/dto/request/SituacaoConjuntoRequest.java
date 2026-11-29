package br.com.fatec.georural.dto.request;

import br.com.fatec.georural.entity.SituacaoConjunto;
import jakarta.validation.constraints.NotNull;

public record SituacaoConjuntoRequest(

        @NotNull(message = "informe a nova situacao")
        SituacaoConjunto situacao) {
}
