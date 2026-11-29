package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.IndicadorFiltrosResponse;
import br.com.fatec.georural.dto.response.IndicadorLinhaResponse;
import br.com.fatec.georural.dto.response.IndicadorSerieResponse;
import br.com.fatec.georural.dto.response.Pagina;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

// US#18. Consulta de resultados com filtros, e as series dos graficos.
@Service
public class ConsultaDeIndicadores {

    // Sem versao informada, vale a PUBLICADA mais recente de cada
    // (indicador, competencia). Nao existe coluna de "vigente": ela e
    // derivada, pela mesma razao que a zona do arquivo sai da ultima
    // movimentacao -- coluna de estado e a que fica mentindo.
    private static final String MAIS_RECENTES = """
            AND v.ver_id IN (
                SELECT ver_id FROM (
                    SELECT ver_id, ROW_NUMBER() OVER (
                               PARTITION BY ver_indicador, ver_competencia
                               ORDER BY ver_publicada_em DESC, ver_id DESC) AS ordem
                      FROM VERSAO_RESULTADO WHERE ver_situacao = 'PUBLICADA')
                 WHERE ordem = 1)
            """;

    private final JdbcTemplate jdbc;

    public ConsultaDeIndicadores(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private record Recorte(String where, List<Object> args) {
    }

    // O municipio sai do atributo que o SICAR grava no DBF, que e o
    // NOME e nao o codigo do IBGE: nao existe tabela de municipio neste
    // banco. Vale para imovel vindo do CAR; com outra fonte, pode vir
    // nulo.
    private static Recorte recorte(String indicador, Long versao, String imovel,
                                   String municipio, String competencia) {
        StringBuilder where = new StringBuilder();
        List<Object> args = new ArrayList<>();

        if (versao != null) {
            where.append(" AND v.ver_id = ?");
            args.add(versao);
        } else {
            where.append(MAIS_RECENTES);
        }
        if (indicador != null && !indicador.isBlank()) {
            where.append(" AND v.ver_indicador = ?");
            args.add(indicador.trim().toUpperCase());
        }
        if (competencia != null && !competencia.isBlank()) {
            where.append(" AND v.ver_competencia = ?");
            args.add(competencia.trim());
        }
        if (imovel != null && !imovel.isBlank()) {
            where.append(" AND UPPER(r.rin_identificador) LIKE ?");
            args.add("%" + imovel.trim().toUpperCase() + "%");
        }
        if (municipio != null && !municipio.isBlank()) {
            where.append(" AND UPPER(JSON_VALUE(f.fet_atributos, '$.municipio')) LIKE ?");
            args.add("%" + municipio.trim().toUpperCase() + "%");
        }
        return new Recorte(where.toString(), args);
    }

    private static final String DE = """
              FROM RESULTADO_INDICADOR r
              JOIN VERSAO_RESULTADO v ON v.ver_id = r.ver_id
              JOIN FEICAO_TRATADA f   ON f.fet_id = r.fet_id
             WHERE 1 = 1
            """;

    public Pagina<IndicadorLinhaResponse> resultados(String indicador, Long versao,
                                                     String imovel, String municipio,
                                                     String competencia,
                                                     int pagina, int tamanho) {
        int p = Math.max(pagina, 0);
        int t = Math.min(Math.max(tamanho, 1), 500);
        Recorte recorte = recorte(indicador, versao, imovel, municipio, competencia);

        Long total = jdbc.queryForObject("SELECT COUNT(*)" + DE + recorte.where(),
                Long.class, recorte.args().toArray());
        long totalItens = total == null ? 0L : total;

        List<Object> args = new ArrayList<>(recorte.args());
        args.add(p * t);
        args.add(t);

        List<IndicadorLinhaResponse> itens = jdbc.query("""
                SELECT v.ver_id, v.ver_indicador, v.ver_competencia, v.ver_situacao,
                       r.rin_identificador, r.rin_area_base_ha, r.rin_valor_ha,
                       r.rin_valor_pct, r.rin_ocorrencias,
                       JSON_VALUE(f.fet_atributos, '$.municipio') AS municipio
                """ + DE + recorte.where()
                + " ORDER BY v.ver_id DESC, r.rin_identificador OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                (rs, i) -> new IndicadorLinhaResponse(
                        rs.getLong("ver_id"), rs.getString("ver_indicador"),
                        rs.getString("ver_competencia"), rs.getString("ver_situacao"),
                        rs.getString("rin_identificador"), rs.getString("municipio"),
                        numero(rs, "rin_area_base_ha"), numero(rs, "rin_valor_ha"),
                        numero(rs, "rin_valor_pct"), rs.getInt("rin_ocorrencias")),
                args.toArray());

        int totalPaginas = (int) Math.ceil(totalItens / (double) t);
        return new Pagina<>(itens, p, t, totalItens, totalPaginas,
                p == 0, p >= totalPaginas - 1);
    }

    public IndicadorSerieResponse series(String indicador, Long versao, String imovel,
                                         String municipio, String competencia,
                                         int quantasFaixas) {
        int faixas = Math.min(Math.max(quantasFaixas, 2), 20);
        Recorte recorte = recorte(indicador, versao, imovel, municipio, competencia);
        Object[] args = recorte.args().toArray();

        IndicadorSerieResponse.Resumo resumo = jdbc.queryForObject("""
                SELECT COUNT(*) AS imoveis, MIN(r.rin_valor_pct) AS minimo,
                       MAX(r.rin_valor_pct) AS maximo, AVG(r.rin_valor_pct) AS media,
                       SUM(r.rin_valor_ha) AS soma_ha
                """ + DE + recorte.where(),
                (rs, i) -> new IndicadorSerieResponse.Resumo(
                        rs.getLong("imoveis"), numero(rs, "minimo"), numero(rs, "maximo"),
                        arredondar(numero(rs, "media")), arredondar(numero(rs, "soma_ha"))),
                args);

        // Indicador percentual tem escala fixa de 0 a 100, entao a
        // legenda nao se mexe ao trocar de versao. O IFC e DENSIDADE,
        // focos por mil hectares, e nao tem teto natural: a escala dele
        // sai dos proprios dados, e a resposta avisa qual foi usada.
        boolean densidade = "IFC".equalsIgnoreCase(indicador == null ? "" : indicador.trim());
        double menor = densidade ? valorOuZero(resumo.minimo()) : 0.0;
        double maior = densidade ? valorOuZero(resumo.maximo()) : 100.0;
        if (maior <= menor) {
            maior = menor + 1;
        }
        double largura = (maior - menor) / faixas;

        List<IndicadorSerieResponse.Faixa> lista = new ArrayList<>();
        for (int k = 0; k < faixas; k++) {
            double de = menor + largura * k;
            double ate = (k == faixas - 1) ? maior : menor + largura * (k + 1);
            boolean ultima = k == faixas - 1;

            List<Object> comFaixa = new ArrayList<>(recorte.args());
            comFaixa.add(de);
            comFaixa.add(ate);
            String limite = ultima
                    ? " AND r.rin_valor_pct >= ? AND r.rin_valor_pct <= ?"
                    : " AND r.rin_valor_pct >= ? AND r.rin_valor_pct < ?";

            Long quantos = jdbc.queryForObject("SELECT COUNT(*)" + DE + recorte.where() + limite,
                    Long.class, comFaixa.toArray());

            lista.add(new IndicadorSerieResponse.Faixa(k + 1,
                    arredondar(de), arredondar(ate),
                    rotulo(de, ate, ultima), quantos == null ? 0L : quantos));
        }

        return new IndicadorSerieResponse(indicador, densidade ? "DOS_DADOS" : "0_A_100",
                lista, resumo);
    }

    public IndicadorFiltrosResponse filtros() {
        List<String> indicadores = jdbc.queryForList(
                "SELECT DISTINCT ver_indicador FROM VERSAO_RESULTADO ORDER BY 1", String.class);
        List<String> competencias = jdbc.queryForList(
                "SELECT DISTINCT ver_competencia FROM VERSAO_RESULTADO ORDER BY 1 DESC",
                String.class);
        List<String> municipios = jdbc.queryForList("""
                SELECT DISTINCT JSON_VALUE(fet_atributos, '$.municipio') AS m
                  FROM FEICAO_TRATADA
                 WHERE JSON_VALUE(fet_atributos, '$.municipio') IS NOT NULL
                 ORDER BY 1
                """, String.class);
        List<IndicadorFiltrosResponse.VersaoResumida> versoes = jdbc.query("""
                SELECT ver_id, ver_indicador, ver_competencia, ver_situacao, ver_registros
                  FROM VERSAO_RESULTADO ORDER BY ver_id DESC
                """, (rs, i) -> new IndicadorFiltrosResponse.VersaoResumida(
                        rs.getLong("ver_id"), rs.getString("ver_indicador"),
                        rs.getString("ver_competencia"), rs.getString("ver_situacao"),
                        rs.getInt("ver_registros")));

        return new IndicadorFiltrosResponse(indicadores, competencias, municipios, versoes);
    }

    private static String rotulo(double de, double ate, boolean ultima) {
        return String.format(java.util.Locale.ROOT, ultima ? "%.1f a %.1f" : "%.1f a <%.1f",
                de, ate);
    }

    private static double valorOuZero(Double v) {
        return v == null ? 0.0 : v;
    }

    private static Double arredondar(Double v) {
        return v == null ? null
                : BigDecimal.valueOf(v).setScale(4, java.math.RoundingMode.HALF_UP).doubleValue();
    }

    private static Double numero(ResultSet rs, String coluna) throws SQLException {
        BigDecimal v = rs.getBigDecimal(coluna);
        return v == null ? null : v.doubleValue();
    }
}