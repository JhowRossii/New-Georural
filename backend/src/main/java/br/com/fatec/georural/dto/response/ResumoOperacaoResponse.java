package br.com.fatec.georural.dto.response;

import java.util.List;

// US#28: "um resumo da operacao (conjuntos publicados, execucoes
// concluidas, registros em quarentena e duracao media)".
//
// Os quatro numeros do topo do painel, mais a quebra por situacao, que
// e o que faz a falha saltar aos olhos sem abrir o Airflow.
public record ResumoOperacaoResponse(
        String periodoDe,
        String periodoAte,
        int conjuntosPublicados,
        int execucoes,
        int concluidas,
        int comRessalva,
        int falhadas,
        int emAndamento,
        long registrosEmQuarentena,
        Double duracaoMediaSegundos,
        List<PorSituacao> porSituacao) {

    public record PorSituacao(String situacao, int quantas) {
    }
}