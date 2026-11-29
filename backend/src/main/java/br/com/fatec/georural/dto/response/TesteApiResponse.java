package br.com.fatec.georural.dto.response;

public record TesteApiResponse(
        boolean respondeu,
        Integer status,
        String tipoDeConteudo,
        String mensagem) {
}
