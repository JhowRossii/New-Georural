package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.ArquivoBruto;

import java.time.Instant;

// Uma linha da lista do acervo. Sem o conjunto: ele e o contexto da
// rota, e repetir o mesmo nome em cada linha so engorda a resposta.
public record ArquivoBrutoResumo(
        Long id,
        String nomeOriginal,
        String hash,
        long tamanhoBytes,
        String tipoConteudo,
        String competencia,
        String enviadoPor,
        Instant recebidoEm) {

    public static ArquivoBrutoResumo de(ArquivoBruto arquivo) {
        return new ArquivoBrutoResumo(
                arquivo.getId(),
                arquivo.getNomeOriginal(),
                arquivo.getHash(),
                arquivo.getTamanhoBytes(),
                arquivo.getTipoConteudo(),
                arquivo.getCompetencia(),
                arquivo.getEnviadoPor().getNome(),
                arquivo.getRecebidoEm());
    }
}
