package br.com.fatec.georural.dto.response;

// US#09: "com o registro de cada transformacao aplicada".
public record TransformacaoResumo(
        int ordem,
        String tipo,
        String camada,
        Integer entrou,
        Integer saiu,
        String detalhe) {
}