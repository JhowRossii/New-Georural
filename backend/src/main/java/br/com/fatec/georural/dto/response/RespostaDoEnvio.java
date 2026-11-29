package br.com.fatec.georural.dto.response;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// O envelope de um envio. O envioId e o mesmo codigo de correlacao que
// saiu no cabecalho e esta em toda linha de log e na linha de auditoria:
// com ele quem enviou acha o que aconteceu sem precisar descrever o
// problema.
//
// porSituacao e um mapa, nao um campo por desfecho, porque a lista de
// desfechos vai crescer e um campo fixo envelheceria o contrato.
public record RespostaDoEnvio(
        String envioId,
        Long conjuntoId,
        String conjuntoNome,
        String competencia,
        int total,
        long aceitos,
        Map<SituacaoEnvio, Long> porSituacao,
        List<ResultadoDoEnvio> arquivos) {

    public static RespostaDoEnvio de(String envioId, Long conjuntoId, String conjuntoNome,
                                     String competencia, List<ResultadoDoEnvio> arquivos) {

        // EnumMap para a contagem sair sempre na ordem do enum, e nao na
        // ordem em que os arquivos chegaram.
        Map<SituacaoEnvio, Long> contagem = arquivos.stream()
                .collect(Collectors.groupingBy(ResultadoDoEnvio::situacao,
                        () -> new EnumMap<>(SituacaoEnvio.class), Collectors.counting()));

        return new RespostaDoEnvio(envioId, conjuntoId, conjuntoNome, competencia,
                arquivos.size(), contagem.getOrDefault(SituacaoEnvio.ACEITO, 0L),
                contagem, arquivos);
    }
}
