package br.com.fatec.georural.dto.response;

import java.time.Instant;

// Um arquivo que ainda nao chegou ao fim do tratamento.
//
// O "porQue" existe para o log da varredura das 5h poder dizer, de cada
// arquivo que NAO disparou, a razao. No projeto anterior isso era a
// diferenca entre "a varredura nao fez nada" e saber o motivo sem abrir
// o banco.
public record ArquivoPendente(
        Long arquivoId,
        Long conjuntoId,
        String nomeOriginal,
        String competencia,
        Instant recebidoEm,
        String rodada,
        String ultimaEtapa,
        String ultimaSituacao,
        boolean disparavel,
        String porQue) {
}