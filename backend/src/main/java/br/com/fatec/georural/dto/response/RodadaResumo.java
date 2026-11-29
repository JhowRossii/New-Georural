package br.com.fatec.georural.dto.response;

import java.time.Instant;

// US#28, uma linha da lista de execucoes do pipeline.
//
// A situacao olha so a ULTIMA tentativa de cada etapa: uma falha ja
// reexecutada com sucesso nao deixa a rodada como FALHOU, e a tentativa
// que falhou continua visivel no detalhe da rodada.
public record RodadaResumo(
        String rodada,
        boolean aberta,
        Long conjuntoId,
        String conjuntoNome,
        Long arquivoId,
        String arquivoNome,
        String competencia,
        String situacao,
        String etapaAtual,
        int etapasAlcancadas,
        int tentativas,
        Instant abertaEm,
        Instant encerradaEm,
        Long duracaoSegundos) {
}