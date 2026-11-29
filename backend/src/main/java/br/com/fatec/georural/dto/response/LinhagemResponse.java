package br.com.fatec.georural.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

// US#17, a parte da linhagem. Desce da versao publicada ate o arquivo
// que entrou, com o hash dele -- e a resposta as perguntas do slide 1/9:
// "qual versao entrou no calculo?" e "o resultado pode ser
// reconstituido?".
//
// Nada aqui e calculado. Cada elo ja esta gravado desde o marco 2.
public record LinhagemResponse(
        VersaoResponse versao,
        Regra regra,
        List<Parametro> parametros,
        List<Insumo> insumos) {

    public record Regra(Long id, String indicador, Integer versao, String descricao,
                        String situacao, LocalDate vigenteDe, Instant criadaEm) {
    }

    public record Parametro(String chave, String valor, String unidade, String descricao) {
    }

    public record Insumo(String papel, String camada, int feicoes, Execucao execucao) {
    }

    // As etapas vem todas, com a tentativa de cada uma: reexecucao nao
    // apaga a tentativa que falhou, e e isso que a trilha precisa
    // mostrar.
    public record Execucao(Long id, String rodada, Instant abertaEm, Instant encerradaEm,
                           List<Etapa> etapas, Arquivo arquivo) {
    }

    public record Etapa(String nome, int tentativa, String situacao, String mensagem,
                        Instant iniciadaEm, Instant encerradaEm) {
    }

    public record Arquivo(Long id, String nome, String hash, long tamanhoBytes,
                          String competencia, String chaveObjeto, Instant recebidoEm,
                          Conjunto conjunto) {
    }

    public record Conjunto(Long id, String nome, String tipo, Integer srs, Fonte fonte) {
    }

    public record Fonte(Long id, String nome, String sigla, String esfera, String url) {
    }
}