package br.com.fatec.georural.dto.response;

// US#21. Resposta da carga da malha e da atribuicao imovel -> municipio.
public record MunicipioCargaResponse(
        String rodada,
        String camada,
        Integer municipios,
        Integer atribuicoes) {
}