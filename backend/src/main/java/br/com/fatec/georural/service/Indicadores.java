package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.MapaResponse;
import br.com.fatec.georural.dto.response.QualidadeResponse;
import br.com.fatec.georural.dto.response.ResultadoResponse;
import br.com.fatec.georural.dto.response.VersaoResponse;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.sql.CallableStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// A porta entre o Java e o PKG_CALCULO. Mesma decisao da Geometrias: o
// calculo mora no banco, junto da geometria, e o Java so manda executar
// e le o resultado. Nenhuma conta de area acontece aqui.
@Service
public class Indicadores {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public Indicadores(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public Long calcularIae(Long execucaoImovel, String camadaImovel,
                            Long execucaoEmbargo, String camadaEmbargo,
                            String competencia, Long usuarioId) {

        try {
            return jdbc.execute((java.sql.Connection conexao) -> {
                try (CallableStatement cs = conexao.prepareCall(
                        "{ ? = call PKG_CALCULO.calcular_iae(?,?,?,?,?,?) }")) {
                    cs.registerOutParameter(1, Types.NUMERIC);
                    cs.setLong(2, execucaoImovel);
                    cs.setString(3, camadaImovel);
                    cs.setLong(4, execucaoEmbargo);
                    cs.setString(5, camadaEmbargo);
                    cs.setString(6, competencia);
                    cs.setLong(7, usuarioId);
                    cs.execute();
                    return cs.getLong(1);
                }
            });
        } catch (DataAccessException falha) {
            throw traduzir(falha);
        }
    }

    public QualidadeResponse qualidade(Long versaoId) {
        String veredito = jdbc.execute((java.sql.Connection conexao) -> {
            try (CallableStatement cs = conexao.prepareCall(
                    "{ ? = call PKG_CALCULO.qualidade(?) }")) {
                cs.registerOutParameter(1, Types.VARCHAR);
                cs.setLong(2, versaoId);
                cs.execute();
                return cs.getString(1);
            }
        });
        return new QualidadeResponse(versaoId, "OK".equals(veredito), veredito);
    }

    public void publicar(Long versaoId, Long usuarioId) {
        try {
            jdbc.update("BEGIN PKG_CALCULO.publicar(?, ?); END;", versaoId, usuarioId);
        } catch (DataAccessException falha) {
            throw traduzir(falha);
        }
    }

    // As excecoes -20051 a -20058 do PKG_CALCULO e dos gatilhos de versao
    // sao regra de negocio com a frase ja escrita, nao defeito. Sem esta
    // traducao elas saem como 500 -- e "a versao ja esta publicada", que e
    // o sistema cumprindo a promessa da US#15, aparece como erro de
    // servidor. O TratadorDeErros ja mapeia RegraDeNegocioException em 409.
    private static RuntimeException traduzir(DataAccessException falha) {
        if (falha.getMostSpecificCause() instanceof SQLException sql
                && sql.getErrorCode() >= 20051 && sql.getErrorCode() <= 20058) {
            return new RegraDeNegocioException(frase(sql.getMessage()));
        }
        return falha;
    }

    // O driver entrega "ORA-20055: <frase>" com ORA-06512 e um link de
    // documentacao embaixo. Para a tela interessa so a frase.
    private static String frase(String bruto) {
        if (bruto == null) {
            return "O banco recusou a operacao.";
        }
        String primeira = bruto.split("\\R", 2)[0].trim();
        int doisPontos = primeira.indexOf(": ");
        return doisPontos >= 0 ? primeira.substring(doisPontos + 2).trim() : primeira;
    }

    public List<VersaoResponse> versoes() {
        var lista = jdbc.query("""
                SELECT v.ver_id, v.ver_indicador, v.rec_id, r.rec_versao, v.ver_competencia,
                       v.ver_situacao, v.ver_registros, v.ver_hash,
                       v.ver_calculada_em, v.ver_publicada_em
                  FROM VERSAO_RESULTADO v JOIN REGRA_CALCULO r ON r.rec_id = v.rec_id
                 ORDER BY v.ver_id DESC
                """, (rs, i) -> new VersaoResponse(
                        rs.getLong("ver_id"), rs.getString("ver_indicador"),
                        rs.getLong("rec_id"), rs.getInt("rec_versao"),
                        rs.getString("ver_competencia"), rs.getString("ver_situacao"),
                        rs.getInt("ver_registros"), rs.getString("ver_hash"),
                        rs.getTimestamp("ver_calculada_em").toInstant(),
                        rs.getTimestamp("ver_publicada_em") == null
                                ? null : rs.getTimestamp("ver_publicada_em").toInstant(),
                        List.of()));

        return lista.stream().map(v -> new VersaoResponse(
                v.id(), v.indicador(), v.regraId(), v.regraVersao(), v.competencia(),
                v.situacao(), v.registros(), v.hash(), v.calculadaEm(), v.publicadaEm(),
                insumos(v.id()))).toList();
    }

    public Optional<VersaoResponse> versao(Long versaoId) {
        return versoes().stream().filter(v -> v.id().equals(versaoId)).findFirst();
    }

    private List<VersaoResponse.InsumoResponse> insumos(Long versaoId) {
        return jdbc.query("""
                SELECT i.vin_papel, e.exe_rodada, i.vin_camada, i.vin_feicoes
                  FROM VERSAO_INSUMO i JOIN EXECUCAO_PIPELINE e ON e.exe_id = i.exe_id
                 WHERE i.ver_id = ? ORDER BY i.vin_papel
                """, (rs, i) -> new VersaoResponse.InsumoResponse(
                        rs.getString("vin_papel"), rs.getString("exe_rodada"),
                        rs.getString("vin_camada"), rs.getInt("vin_feicoes")),
                versaoId);
    }

    public List<ResultadoResponse> resultados(Long versaoId) {
        var detalhes = new LinkedHashMap<Long, List<ResultadoResponse.DetalheResponse>>();
        jdbc.query("""
                SELECT d.rin_id, d.rde_categoria, d.rde_identificador, d.rde_area_ha, d.rde_pct
                  FROM RESULTADO_DETALHE d JOIN RESULTADO_INDICADOR r ON r.rin_id = d.rin_id
                 WHERE r.ver_id = ? ORDER BY d.rde_area_ha DESC
                """, rs -> {
                    detalhes.computeIfAbsent(rs.getLong("rin_id"), k -> new ArrayList<>())
                            .add(new ResultadoResponse.DetalheResponse(
                                    rs.getString("rde_categoria"), rs.getString("rde_identificador"),
                                    rs.getDouble("rde_area_ha"), rs.getDouble("rde_pct")));
                }, versaoId);

        return jdbc.query("""
                SELECT rin_id, rin_identificador, rin_area_base_ha, rin_valor_ha,
                       rin_valor_pct, rin_ocorrencias
                  FROM RESULTADO_INDICADOR WHERE ver_id = ?
                 ORDER BY rin_valor_pct DESC, rin_id
                """, (rs, i) -> {
                    long id = rs.getLong("rin_id");
                    return new ResultadoResponse(id, rs.getString("rin_identificador"),
                            rs.getDouble("rin_area_base_ha"), rs.getDouble("rin_valor_ha"),
                            rs.getDouble("rin_valor_pct"), rs.getInt("rin_ocorrencias"),
                            detalhes.getOrDefault(id, List.of()));
                }, versaoId);
    }

    // US#05. A simplificacao e o que torna o mapa possivel: o limite do
    // Parana tem 28.390 vertices e cai para 953 a 500 metros. Se ela
    // devolver nulo -- acontece quando a tolerancia engole a feicao
    // inteira -- volta a geometria original, porque sumir do mapa e pior
    // que pesar nele.
    public MapaResponse mapa(Long versaoId, double toleranciaMetros) {
        var presentes = new LinkedHashSet<String>();
        var feicoes = new ArrayList<MapaResponse.Feicao>();

        jdbc.query("""
                SELECT f.fet_identificador, f.fet_area_ha,
                       SDO_UTIL.TO_GEOJSON(NVL(SDO_UTIL.SIMPLIFY(f.fet_geom, ?), f.fet_geom)) AS geojson,
                       v.ver_indicador,
                       r.rin_valor_ha, r.rin_valor_pct, r.rin_ocorrencias
                  FROM VERSAO_INSUMO i
                  JOIN VERSAO_RESULTADO v ON v.ver_id = i.ver_id
                  JOIN FEICAO_TRATADA f ON f.exe_id = i.exe_id AND f.fet_camada = i.vin_camada
                  LEFT JOIN RESULTADO_INDICADOR r ON r.fet_id = f.fet_id AND r.ver_id = i.ver_id
                 WHERE i.ver_id = ? AND i.vin_papel = 'IMOVEL'
                 ORDER BY f.fet_id
                """, rs -> {
                    var propriedades = new LinkedHashMap<String, Object>();
                    propriedades.put("identificador", rs.getString("fet_identificador"));
                    propriedades.put("areaHa", arredondar(rs.getDouble("fet_area_ha")));

                    // A chave do indicador so existe quando ha resultado.
                    // Zero e resultado; ausente e falta de calculo.
                    rs.getDouble("rin_valor_ha");
                    if (!rs.wasNull()) {
                        String indicador = rs.getString("ver_indicador").toLowerCase(
                                java.util.Locale.ROOT);
                        propriedades.put(indicador, Map.of(
                                "ha", arredondar(rs.getDouble("rin_valor_ha")),
                                "pct", arredondar(rs.getDouble("rin_valor_pct")),
                                "ocorrencias", rs.getInt("rin_ocorrencias")));
                        presentes.add(indicador);
                    }

                    feicoes.add(new MapaResponse.Feicao("Feature", propriedades,
                            json.readTree(rs.getString("geojson"))));
                }, toleranciaMetros, versaoId);

        return MapaResponse.de(List.copyOf(presentes), feicoes);
    }

    private static double arredondar(double valor) {
        return Math.round(valor * 10_000d) / 10_000d;
    }
}