package br.com.fatec.georural.dto.response;

public record ResultadoDoEnvio(
        String nomeArquivo,
        SituacaoEnvio situacao,
        String motivo,
        Long arquivoId,
        Long arquivoExistenteId,
        long tamanhoBytes,
        String hash) {

    public static ResultadoDoEnvio aceito(String nome, Long id, long tamanho, String hash) {
        return new ResultadoDoEnvio(nome, SituacaoEnvio.ACEITO,
                "Guardado na zona bruta.", id, null, tamanho, hash);
    }

    public static ResultadoDoEnvio duplicado(String nome, Long existenteId, long tamanho, String hash) {
        return new ResultadoDoEnvio(nome, SituacaoEnvio.DUPLICADO,
                "Este arquivo ja esta no acervo, com o mesmo conteudo e a mesma competencia.",
                null, existenteId, tamanho, hash);
    }

    public static ResultadoDoEnvio recusado(String nome, SituacaoEnvio situacao, String motivo) {
        return new ResultadoDoEnvio(nome, situacao, motivo, null, null, 0L, null);
    }
}
