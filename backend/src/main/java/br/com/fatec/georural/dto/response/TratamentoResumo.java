package br.com.fatec.georural.dto.response;

import java.util.List;

public record TratamentoResumo(
        String rodada,
        List<CamadaTratada> camadas,
        List<TransformacaoResumo> transformacoes) {
}