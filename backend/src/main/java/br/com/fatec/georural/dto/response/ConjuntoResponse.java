package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.ConjuntoDados;

import java.time.Instant;

public record ConjuntoResponse(
        Long id,
        Long fonteId,
        String fonteNome,
        String fonteSigla,
        Long tipoId,
        String tipoCodigo,
        String tipoNome,
        String nome,
        String descricao,
        Integer srs,
        String cobertura,
        String periodicidade,
        String formaEntrada,
        String apiEndpoint,
        String apiFormato,
        String situacao,
        String cadastradoPor,
        Instant cadastradoEm) {

    public static ConjuntoResponse de(ConjuntoDados conjunto) {
        return new ConjuntoResponse(
                conjunto.getId(),
                conjunto.getFonte().getId(),
                conjunto.getFonte().getNome(),
                conjunto.getFonte().getSigla(),
                conjunto.getTipo().getId(),
                conjunto.getTipo().getCodigo(),
                conjunto.getTipo().getNome(),
                conjunto.getNome(),
                conjunto.getDescricao(),
                conjunto.getSrs(),
                conjunto.getCobertura().name(),
                conjunto.getPeriodicidade().name(),
                conjunto.getFormaEntrada().name(),
                conjunto.getApiEndpoint(),
                conjunto.getApiFormato() == null ? null : conjunto.getApiFormato().name(),
                conjunto.getSituacao().name(),
                conjunto.getCadastradoPor().getNome(),
                conjunto.getDataCadastro());
    }
}
