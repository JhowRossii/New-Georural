package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.ResumoOperacaoResponse;
import br.com.fatec.georural.dto.response.RodadaResumo;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// US#28: o painel da operacao -- "para identificar falhas rapidamente
// sem precisar abrir o Airflow".
@Service
public class PainelDaOperacao {

    // A situacao de uma rodada sai da ULTIMA tentativa de cada etapa.
    // Contar todas as tentativas deixaria FALHOU para sempre qualquer
    // rodada que ja tenha falhado uma vez, mesmo depois de consertada.
    private static final String ULTIMAS = """
            WITH ultima AS (
                SELECT exe_id, eta_nome, eta_situacao, eta_tentativa, eta_resultado, eta_iniciada_em, eta_encerrada_em,
                       CASE eta_nome WHEN 'INGESTAO' THEN 1 WHEN 'VALIDACAO' THEN 2 WHEN 'TRATAMENTO' THEN 3 WHEN 'CALCULO' THEN 4 WHEN 'QUALIDADE' THEN 5 WHEN 'PUBLICACAO' THEN 6 END AS ordem,
                       ROW_NUMBER() OVER (PARTITION BY exe_id, eta_nome
                                          ORDER BY eta_tentativa DESC) AS rn
                  FROM ETAPA_EXECUCAO),
            ordenada AS (
                SELECT u.*, LAG(eta_encerrada_em) OVER (PARTITION BY exe_id ORDER BY ordem) AS anterior_fim,
                       LAG(JSON_VALUE(eta_resultado, '$.versaoId')) OVER (PARTITION BY exe_id ORDER BY ordem) AS anterior_versao,
                       ROW_NUMBER() OVER (PARTITION BY exe_id ORDER BY ordem) AS posicao
                  FROM ultima u WHERE rn = 1),
            estado AS (
                SELECT exe_id,
                       COUNT(*) AS etapas,
                       SUM(CASE WHEN eta_situacao = 'FALHOU'       THEN 1 ELSE 0 END) AS falhou,
                       SUM(CASE WHEN eta_situacao = 'EM_ANDAMENTO' THEN 1 ELSE 0 END) AS andando,
                       SUM(CASE WHEN eta_situacao = 'COM_RESSALVA' THEN 1 ELSE 0 END) AS ressalva,
                       SUM(eta_tentativa) AS tentativas,
                       MAX(eta_nome) KEEP (DENSE_RANK LAST ORDER BY ordem) AS etapa_atual,
                       SUM(CASE WHEN ordem <> posicao OR (ordem > 1 AND (anterior_fim IS NULL OR eta_iniciada_em < anterior_fim))
                           OR (eta_situacao IN ('CONCLUIDA','COM_RESSALVA') AND ordem = 2 AND
                               (NVL(JSON_VALUE(eta_resultado, '$.aptoParaTratamento'),'false') <> 'true' OR NVL(JSON_VALUE(eta_resultado, '$.versaoSelecao'),'0') <> '2'))
                           OR (eta_situacao IN ('CONCLUIDA','COM_RESSALVA') AND ordem IN (5,6) AND
                               (JSON_VALUE(eta_resultado, '$.versaoId') IS NULL OR anterior_versao IS NULL OR JSON_VALUE(eta_resultado, '$.versaoId') <> anterior_versao))
                           OR (eta_situacao IN ('CONCLUIDA','COM_RESSALVA') AND ordem = 5 AND NVL(JSON_VALUE(eta_resultado, '$.aprovada'),'false') <> 'true')
                           THEN 1 ELSE 0 END) AS inconsistente,
                       SUM(CASE WHEN ordem = 6 AND eta_situacao = 'CONCLUIDA' THEN 1 ELSE 0 END) AS publicada
                  FROM ordenada GROUP BY exe_id)
            """;

    private final JdbcTemplate jdbc;

    public PainelDaOperacao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private record Recorte(String where, List<Object> args) {
    }

    private static Recorte recorte(Long conjuntoId, String de, String ate) {
        StringBuilder where = new StringBuilder();
        List<Object> args = new ArrayList<>();

        if (conjuntoId != null) {
            where.append(" AND e.con_id = ?");
            args.add(conjuntoId);
        }
        if (de != null && !de.isBlank()) {
            where.append(" AND e.exe_aberta_em >= ?");
            args.add(Timestamp.from(dia(de).atStartOfDay().toInstant(java.time.ZoneOffset.UTC)));
        }
        if (ate != null && !ate.isBlank()) {
            where.append(" AND e.exe_aberta_em < ?");
            args.add(Timestamp.from(dia(ate).plusDays(1).atStartOfDay().toInstant(java.time.ZoneOffset.UTC)));
        }
        return new Recorte(where.toString(), args);
    }

    private static LocalDate dia(String texto) {
        try {
            return LocalDate.parse(texto.trim());
        } catch (RuntimeException invalida) {
            throw new RegraDeNegocioException(
                    "A data \"" + texto + "\" nao esta no formato AAAA-MM-DD.");
        }
    }

    public Pagina<RodadaResumo> execucoes(Long conjuntoId, String situacao, String de, String ate,
                                          int pagina, int tamanho) {
        int p = Math.max(pagina, 0);
        int t = Math.min(Math.max(tamanho, 1), 200);
        Recorte r = recorte(conjuntoId, de, ate);

        List<RodadaResumo> todas = jdbc.query(ULTIMAS + """
                SELECT e.exe_rodada, e.exe_aberta_em, e.exe_encerrada_em,
                       c.con_id, c.con_nome, t.tip_codigo,
                       a.arq_id, a.arq_nome_original, a.arq_competencia,
                       NVL(s.etapas, 0) AS etapas, NVL(s.falhou, 0) AS falhou,
                       NVL(s.andando, 0) AS andando, NVL(s.ressalva, 0) AS ressalva,
                       NVL(s.tentativas, 0) AS tentativas, s.etapa_atual,
                       NVL(s.inconsistente, 0) AS inconsistente, NVL(s.publicada, 0) AS publicada
                  FROM EXECUCAO_PIPELINE e
                  JOIN CONJUNTO_DADOS c ON c.con_id = e.con_id
                  JOIN TIPO_CONJUNTO t ON t.tip_id = c.tip_id
                  JOIN ARQUIVO_BRUTO a  ON a.arq_id = e.arq_id
                  LEFT JOIN estado s    ON s.exe_id = e.exe_id
                 WHERE 1 = 1
                """ + r.where() + " ORDER BY e.exe_aberta_em DESC",
                (rs, i) -> montar(rs), r.args().toArray());

        // O filtro de situacao e derivado, entao nao da para joga-lo no
        // WHERE sem repetir a regra em SQL -- e regra repetida em dois
        // lugares diverge no dia em que um muda.
        List<RodadaResumo> filtradas = (situacao == null || situacao.isBlank())
                ? todas
                : todas.stream()
                       .filter(x -> x.situacao().equals(situacao.trim().toUpperCase(Locale.ROOT)))
                       .toList();

        int inicio = (int) Math.min((long) p * t, filtradas.size());
        int fim = Math.min(inicio + t, filtradas.size());
        int totalPaginas = (int) Math.ceil(filtradas.size() / (double) t);

        return new Pagina<>(filtradas.subList(inicio, fim), p, t, filtradas.size(),
                totalPaginas, p == 0, p >= totalPaginas - 1);
    }

    public ResumoOperacaoResponse resumo(Long conjuntoId, String de, String ate) {
        var primeira = execucoes(conjuntoId, null, de, ate, 0, 200);
        List<RodadaResumo> todas = new ArrayList<>(primeira.itens());
        for (int pagina = 1; pagina < primeira.totalPaginas(); pagina++) {
            todas.addAll(execucoes(conjuntoId, null, de, ate, pagina, 200).itens());
        }

        Map<String, Integer> contagem = new LinkedHashMap<>();
        for (RodadaResumo x : todas) {
            contagem.merge(x.situacao(), 1, Integer::sum);
        }

        Double media = todas.stream()
                .map(RodadaResumo::duracaoSegundos)
                .filter(d -> d != null && d >= 0)
                .mapToLong(Long::longValue)
                .average().stream().boxed().findFirst().orElse(null);

        Integer publicados = jdbc.queryForObject("""
                SELECT COUNT(DISTINCT e.con_id)
                  FROM VERSAO_RESULTADO v
                  JOIN VERSAO_INSUMO i     ON i.ver_id = v.ver_id
                  JOIN EXECUCAO_PIPELINE e ON e.exe_id = i.exe_id
                 WHERE v.ver_situacao = 'PUBLICADA'
                """, Integer.class);

        StringBuilder onde = new StringBuilder("SELECT COUNT(*) FROM QUARENTENA q WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (de != null && !de.isBlank()) {
            onde.append(" AND q.qua_detectado_em >= ?");
            args.add(Timestamp.from(dia(de).atStartOfDay().toInstant(java.time.ZoneOffset.UTC)));
        }
        if (ate != null && !ate.isBlank()) {
            onde.append(" AND q.qua_detectado_em < ?");
            args.add(Timestamp.from(dia(ate).plusDays(1).atStartOfDay().toInstant(java.time.ZoneOffset.UTC)));
        }
        Long quarentena = jdbc.queryForObject(onde.toString(), Long.class, args.toArray());

        List<ResumoOperacaoResponse.PorSituacao> porSituacao = contagem.entrySet().stream()
                .map(x -> new ResumoOperacaoResponse.PorSituacao(x.getKey(), x.getValue()))
                .toList();

        return new ResumoOperacaoResponse(de, ate,
                publicados == null ? 0 : publicados,
                todas.size(),
                contagem.getOrDefault("CONCLUIDA", 0),
                contagem.getOrDefault("COM_RESSALVA", 0),
                contagem.getOrDefault("FALHOU", 0),
                contagem.getOrDefault("EM_ANDAMENTO", 0),
                quarentena == null ? 0L : quarentena,
                media == null ? null : Math.round(media * 10.0) / 10.0,
                porSituacao);
    }

    private static RodadaResumo montar(ResultSet rs) throws SQLException {
        int falhou = rs.getInt("falhou");
        int andando = rs.getInt("andando");
        int ressalva = rs.getInt("ressalva");
        int etapas = rs.getInt("etapas");

        String situacao;
        if (rs.getInt("inconsistente") > 0) {
            situacao = "INCONSISTENTE";
        } else if (falhou > 0) {
            situacao = "FALHOU";
        } else if (andando > 0) {
            situacao = "EM_ANDAMENTO";
        } else if (etapas == 6 && rs.getInt("publicada") == 1) {
            situacao = ressalva > 0 ? "COM_RESSALVA" : "CONCLUIDA";
        } else if (rs.getTimestamp("exe_encerrada_em") != null) {
            situacao = "INCONSISTENTE";
        } else {
            situacao = "PENDENTE";
        }

        Instant abertaEm = instante(rs, "exe_aberta_em");
        Instant encerradaEm = instante(rs, "exe_encerrada_em");
        Long duracao = (abertaEm == null || encerradaEm == null)
                ? null : encerradaEm.getEpochSecond() - abertaEm.getEpochSecond();

        return new RodadaResumo(
                rs.getString("exe_rodada"), encerradaEm == null,
                rs.getLong("con_id"), rs.getString("con_nome"),
                rs.getLong("arq_id"), rs.getString("arq_nome_original"),
                rs.getString("arq_competencia"),
                situacao, rs.getString("etapa_atual"), etapas,
                rs.getInt("tentativas"), abertaEm, encerradaEm, duracao);
    }

    private static Instant instante(ResultSet rs, String coluna) throws SQLException {
        Timestamp t = rs.getTimestamp(coluna);
        return t == null ? null : t.toInstant();
    }
}