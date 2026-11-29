package br.com.fatec.georural.dto.response;

// US#29. O que a coleta por API devolve.
//
// O "envio" e o mesmo ResultadoDoEnvio do upload manual, de proposito:
// o arquivo que chegou pela API entra na zona bruta pela MESMA porta e
// com a MESMA identidade (conjunto, competencia, hash). E por isso que
// coletar duas vezes no mesmo mes, com a fonte inalterada, devolve
// DUPLICADO em vez de empilhar copia -- a idempotencia que a US#29
// exige ja estava resolvida pela chave unica, nao precisou de controle
// novo.
public record ColetaResponse(
        Long conjuntoId,
        String conjuntoNome,
        String endereco,
        int status,
        String tipoConteudo,
        long bytesBaixados,
        String nomeArquivo,
        ResultadoDoEnvio envio,
        ItemDoLote processamento) {
}