package br.com.fatec.georural.dto.response;

import java.util.List;

// US#19: comparar duas versoes publicadas de um mesmo indicador e dizer
// o que mudou e o motivo -- dado de origem, regra ou parametro.
//
// Os tres motivos ja estao gravados em cada versao: sao os mesmos campos
// que o PKG_CALCULO.hash_da_versao mistura. Comparar e ler, nao calcular,
// entao esta US nao tem migracao nenhuma.
//
// A comparacao e por IMOVEL, nao por arquivo. O indicador e por imovel,
// e e isso que torna comparavel um CAR novo do MESMO imovel -- que e
// justamente o caso em que o motivo e "dado de origem". Exigir o mesmo
// arquivo tornaria esse motivo inalcancavel. Imovel que so existe de um
// lado sai como ENTROU ou SAIU, nunca como variacao.
//
// delta = B - A, na ordem que o chamador pediu.
public record ComparacaoResponse(
        VersaoResponse a,
        VersaoResponse b,
        List<String> motivos,
        RegraComparada regra,
        List<ParametroComparado> parametros,
        List<InsumoComparado> insumos,
        Resumo resumo,
        List<ImovelComparado> imoveis) {

    public record RegraComparada(
            boolean mudou, Long idA, Long idB,
            Integer versaoA, Integer versaoB,
            String descricaoA, String descricaoB) {
    }

    public record ParametroComparado(
            String chave, String situacao,
            String valorA, String valorB, String unidade) {
    }

    // O hash do arquivo e a identidade dele no sistema (US#07). Dois
    // insumos com o mesmo hash sao os mesmos bytes, e o auditor ve isso
    // sem abrir o pacote; hash diferente e dado de origem diferente.
    public record InsumoComparado(
            String papel, String situacao,
            String rodadaA, String rodadaB,
            String camadaA, String camadaB,
            Integer feicoesA, Integer feicoesB,
            String arquivoA, String arquivoB,
            String hashArquivoA, String hashArquivoB) {
    }

    public record Resumo(
            int emComum, int alterou, int igual, int entrou, int saiu, int ambiguo,
            Double maiorVariacaoHa, String imovelDaMaiorVariacao) {
    }

    // AMBIGUO: um dos lados tem mais de uma linha para o mesmo
    // identificador, entao nao existe UM valor para comparar. Acontece em
    // versao calculada feicao a feicao, como o IAE da versao 3. Inventar
    // um numero ali seria pior do que dizer que nao da.
    public record ImovelComparado(
            String identificador, String situacao,
            Integer linhasA, Integer linhasB,
            Double baseHaA, Double baseHaB,
            Double valorHaA, Double valorHaB, Double deltaHa,
            Double valorPctA, Double valorPctB, Double deltaPct,
            Integer ocorrenciasA, Integer ocorrenciasB) {
    }
}