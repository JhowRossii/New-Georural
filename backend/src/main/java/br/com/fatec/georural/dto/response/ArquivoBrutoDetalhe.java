package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.MovimentacaoZona;

import java.time.Instant;
import java.util.List;

// O detalhe de um arquivo do acervo, com a trajetoria pelas zonas.
//
// chaveObjeto e exposto de proposito: a US#07 promete poder PROVAR que
// o dado usado num calculo e identico ao recebido, e para isso o
// auditor precisa saber onde o objeto esta guardado. A chave sozinha
// nao da acesso -- o bucket e privado.
public record ArquivoBrutoDetalhe(
        Long id,
        Long conjuntoId,
        String conjuntoNome,
        String tipoCodigo,
        String fonteSigla,
        String nomeOriginal,
        String hash,
        long tamanhoBytes,
        String tipoConteudo,
        String competencia,
        String chaveObjeto,
        String zonaAtual,
        String enviadoPor,
        Instant recebidoEm,
        List<MovimentacaoResponse> trajetoria) {

    public static ArquivoBrutoDetalhe de(ArquivoBruto arquivo, List<MovimentacaoZona> trajetoria) {
        var conjunto = arquivo.getConjunto();

        // A zona atual e a ultima chegada registrada. Nao existe coluna
        // para ela: coluna de estado e trilha de eventos podem divergir,
        // e quando divergem ninguem sabe qual das duas mente.
        String zonaAtual = trajetoria.isEmpty()
                ? null
                : trajetoria.get(trajetoria.size() - 1).getZona().name();

        return new ArquivoBrutoDetalhe(
                arquivo.getId(),
                conjunto.getId(),
                conjunto.getNome(),
                conjunto.getTipo().getCodigo(),
                conjunto.getFonte().getSigla(),
                arquivo.getNomeOriginal(),
                arquivo.getHash(),
                arquivo.getTamanhoBytes(),
                arquivo.getTipoConteudo(),
                arquivo.getCompetencia(),
                arquivo.getChaveObjeto(),
                zonaAtual,
                arquivo.getEnviadoPor().getNome(),
                arquivo.getRecebidoEm(),
                trajetoria.stream().map(MovimentacaoResponse::de).toList());
    }
}
