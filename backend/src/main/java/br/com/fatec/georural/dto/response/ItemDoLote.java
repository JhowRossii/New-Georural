package br.com.fatec.georural.dto.response;

// O desfecho de UM arquivo dentro de um lote. Mesma ideia do
// ResultadoDoEnvio da US#34.01, um nivel adiante: la era "entrou no
// acervo?", aqui e "andou no pipeline?".
public record ItemDoLote(
        Long arquivoId,
        String rodada,
        boolean completou,
        String parouEm,
        boolean rodadaEncerrada,
        String situacao,
        String mensagem,
        RodadaResponse estado) {
}