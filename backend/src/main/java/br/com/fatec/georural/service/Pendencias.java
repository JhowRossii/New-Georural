package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.ArquivoPendente;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

// US#10 -- o que o agendador pergunta quando acorda.
//
// Pendente aqui NAO e um campo de situacao no arquivo: e derivado do
// pipeline. Arquivo sem TRATAMENTO concluido esta pendente, ponto. A
// ARQUIVO_BRUTO nao tem coluna de situacao, e e melhor assim -- no
// projeto anterior existia uma, e ela divergia do que o pipeline tinha
// de fato feito.
//
// Classe propria e nao um metodo no LoteDeProcessamento: aquele servico
// nao conhece JdbcTemplate e nao precisa passar a conhecer so por causa
// de uma consulta.
@Service
public class Pendencias {

    private static final int TETO = 200;

    // A ultima etapa que ESTE arquivo viu, de qualquer rodada dele.
    // Ordena por iniciada_em e desempata por eta_id porque duas etapas
    // podem nascer no mesmo centesimo de segundo.
    private static final String ULTIMA = """
            WITH ultima AS (
                SELECT e.arq_id, e.exe_rodada, t.eta_nome, t.eta_situacao,
                       ROW_NUMBER() OVER (PARTITION BY e.arq_id
                                          ORDER BY t.eta_iniciada_em DESC,
                                                   t.eta_id DESC) AS rn
                  FROM EXECUCAO_PIPELINE e
                  JOIN ETAPA_EXECUCAO t ON t.exe_id = e.exe_id)
            """;

    private final JdbcTemplate jdbc;

    public Pendencias(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<ArquivoPendente> pendentes(Long conjuntoId, Integer limite) {
        int teto = (limite == null || limite < 1) ? 50 : Math.min(limite, TETO);

        StringBuilder sql = new StringBuilder(ULTIMA + """
                SELECT a.arq_id, a.con_id, a.arq_nome_original, a.arq_competencia,
                       a.arq_recebido_em, u.exe_rodada, u.eta_nome, u.eta_situacao
                  FROM ARQUIVO_BRUTO a
                  LEFT JOIN ultima u ON u.arq_id = a.arq_id AND u.rn = 1
                 WHERE NOT EXISTS (
                           SELECT 1
                             FROM EXECUCAO_PIPELINE e2
                             JOIN ETAPA_EXECUCAO t2 ON t2.exe_id = e2.exe_id
                            WHERE e2.arq_id = a.arq_id
                              AND t2.eta_nome = 'TRATAMENTO'
                              AND t2.eta_situacao IN ('CONCLUIDA', 'COM_RESSALVA'))
                """);

        List<Object> args = new ArrayList<>();
        if (conjuntoId != null) {
            sql.append(" AND a.con_id = ?");
            args.add(conjuntoId);
        }
        sql.append(" ORDER BY a.arq_recebido_em, a.arq_id FETCH FIRST ? ROWS ONLY");
        args.add(teto);

        return jdbc.query(sql.toString(), (rs, i) -> montar(rs), args.toArray());
    }

    private static ArquivoPendente montar(ResultSet rs) throws SQLException {
        String etapa = rs.getString("eta_nome");
        String situacao = rs.getString("eta_situacao");
        Timestamp recebido = rs.getTimestamp("arq_recebido_em");

        boolean disparavel;
        String porQue;

        if (etapa == null) {
            disparavel = true;
            porQue = "Nunca entrou no pipeline.";
        } else if ("EM_ANDAMENTO".equals(situacao)) {
            // Nao e falha: e etapa rodando agora. Disparar de novo
            // criaria duas rodadas sobre o mesmo arquivo.
            disparavel = false;
            porQue = "A etapa " + etapa + " esta EM_ANDAMENTO agora.";
        } else {
            disparavel = true;
            porQue = "Parou em " + etapa + " com " + situacao + ".";
        }

        return new ArquivoPendente(
                rs.getLong("arq_id"), rs.getLong("con_id"),
                rs.getString("arq_nome_original"), rs.getString("arq_competencia"),
                recebido == null ? null : recebido.toInstant(),
                rs.getString("exe_rodada"), etapa, situacao, disparavel, porQue);
    }
}