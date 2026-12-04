package br.com.fatec.georural.dto.response;

import br.com.fatec.georural.entity.Auditoria;
import java.time.Instant;

public record AuditoriaResponse(Long id, Long usuarioId, String usuarioNome,
        String acao, String entidade, Long registroId, String dadosAntigos,
        String dadosNovos, String origem, String ip, String rota,
        Integer resultado, String correlacao, Instant dataHora) {
    public static AuditoriaResponse de(Auditoria a) {
        return new AuditoriaResponse(a.getId(), a.getUsuarioId(), a.getUsuarioNome(),
                a.getOperacao(), a.getEntidadeAfetada(), a.getRegistroId(),
                a.getDadosAntigos(), a.getDadosNovos(), a.getOrigem(), a.getIpOrigem(),
                a.getRota(), a.getResultado(), a.getCorrelacao(), a.getDataHora());
    }
}
