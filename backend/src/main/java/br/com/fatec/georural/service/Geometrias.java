package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.CamadaTratada;
import br.com.fatec.georural.dto.response.LimiteResponse;
import br.com.fatec.georural.dto.response.TransformacaoResumo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.StringReader;
import java.sql.CallableStatement;
import java.sql.Types;
import java.util.List;
import java.util.Optional;

// A unica porta entre o Java e a geometria. Nenhuma entidade JPA toca
// as tabelas da zona tratada, de proposito: assim a geometria nunca
// vira objeto Java, nunca e medida fora do banco, e a US#01 fica com um
// lugar so para a medida.
//
// WKT vai por fluxo de caracteres, nao por setString: um municipio do
// Parana passa de 400 mil caracteres e o driver do Oracle recusa string
// maior que 32.766 em parametro de PL/SQL.
@Service
public class Geometrias {

    private final JdbcTemplate jdbc;

    public Geometrias(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String gravarFeicao(Long execucaoId, Long arquivoId, Long conjuntoId,
                               String camada, String identificador, String wkt,
                               String atributosJson, Double areaDeclarada,
                               String limiteCodigo) {

        return jdbc.execute((java.sql.Connection conexao) -> {
            try (CallableStatement cs = conexao.prepareCall(
                    "{ ? = call PKG_TRATAMENTO.gravar_feicao(?,?,?,?,?,?,?,?,?) }")) {
                cs.registerOutParameter(1, Types.VARCHAR);
                cs.setLong(2, execucaoId);
                cs.setLong(3, arquivoId);
                cs.setLong(4, conjuntoId);
                cs.setString(5, camada);
                cs.setString(6, identificador);
                cs.setCharacterStream(7, new StringReader(wkt), wkt.length());
                if (atributosJson == null) {
                    cs.setNull(8, Types.CLOB);
                } else {
                    cs.setCharacterStream(8, new StringReader(atributosJson), atributosJson.length());
                }
                if (areaDeclarada == null) {
                    cs.setNull(9, Types.NUMERIC);
                } else {
                    cs.setDouble(9, areaDeclarada);
                }
                cs.setString(10, limiteCodigo);
                cs.execute();
                return cs.getString(1);
            }
        });
    }

    public void dissolver(Long execucaoId, String camada) {
        jdbc.update("BEGIN PKG_TRATAMENTO.dissolver(?, ?); END;", execucaoId, camada);
    }

    public void registrar(Long execucaoId, String tipo, String camada,
                          Integer entrou, Integer saiu, String detalhe) {
        jdbc.update("BEGIN PKG_TRATAMENTO.registrar(?, ?, ?, ?, ?, ?); END;",
                execucaoId, tipo, camada, entrou, saiu, detalhe);
    }

    public void construirLimite(String codigo, String nome, Long execucaoId,
                                Long arquivoId, Long usuarioId) {
        jdbc.update("BEGIN PKG_TRATAMENTO.construir_limite(?, ?, ?, ?, ?); END;",
                codigo, nome, execucaoId, arquivoId, usuarioId);
    }

    public List<CamadaTratada> camadas(Long execucaoId) {
        return jdbc.query("""
                SELECT f.fet_camada,
                       COUNT(*)                                AS feicoes,
                       SUM(f.fet_area_ha)                      AS area_ha,
                       SUM(CASE WHEN f.fet_recortada = 'S' THEN 1 ELSE 0 END) AS recortadas,
                       MIN(d.cdi_area_ha)                      AS area_dissolvida_ha
                  FROM FEICAO_TRATADA f
                  LEFT JOIN CAMADA_DISSOLVIDA d
                         ON d.exe_id = f.exe_id AND d.cdi_camada = f.fet_camada
                 WHERE f.exe_id = ?
                 GROUP BY f.fet_camada
                 ORDER BY f.fet_camada
                """,
                (rs, linha) -> new CamadaTratada(
                        rs.getString("fet_camada"),
                        rs.getInt("feicoes"),
                        arredondar(rs.getDouble("area_ha")),
                        rs.getInt("recortadas"),
                        rs.getObject("area_dissolvida_ha") == null
                                ? null : arredondar(rs.getDouble("area_dissolvida_ha"))),
                execucaoId);
    }

    public List<TransformacaoResumo> transformacoes(Long execucaoId) {
        return jdbc.query("""
                SELECT tra_ordem, tra_tipo, tra_camada, tra_entrou, tra_saiu, tra_detalhe
                  FROM TRANSFORMACAO_APLICADA
                 WHERE exe_id = ?
                 ORDER BY tra_ordem
                """,
                (rs, linha) -> new TransformacaoResumo(
                        rs.getInt("tra_ordem"), rs.getString("tra_tipo"),
                        rs.getString("tra_camada"),
                        inteiro(rs.getObject("tra_entrou")),
                        inteiro(rs.getObject("tra_saiu")),
                        rs.getString("tra_detalhe")),
                execucaoId);
    }

    public Optional<LimiteResponse> limite(String codigo) {
        return jdbc.query("""
                SELECT lim_codigo, lim_nome, lim_area_ha, lim_feicoes, lim_criado_em
                  FROM LIMITE_RECORTE WHERE lim_codigo = ?
                """,
                (rs, linha) -> new LimiteResponse(
                        rs.getString("lim_codigo"), rs.getString("lim_nome"),
                        arredondar(rs.getDouble("lim_area_ha")), rs.getInt("lim_feicoes"),
                        rs.getTimestamp("lim_criado_em").toInstant()),
                codigo).stream().findFirst();
    }

    public List<LimiteResponse> limites() {
        return jdbc.query("""
                SELECT lim_codigo, lim_nome, lim_area_ha, lim_feicoes, lim_criado_em
                  FROM LIMITE_RECORTE ORDER BY lim_codigo
                """,
                (rs, linha) -> new LimiteResponse(
                        rs.getString("lim_codigo"), rs.getString("lim_nome"),
                        arredondar(rs.getDouble("lim_area_ha")), rs.getInt("lim_feicoes"),
                        rs.getTimestamp("lim_criado_em").toInstant()));
    }

    public int apagarDaExecucao(Long execucaoId) {
        jdbc.update("DELETE FROM CAMADA_DISSOLVIDA WHERE exe_id = ?", execucaoId);
        jdbc.update("DELETE FROM TRANSFORMACAO_APLICADA WHERE exe_id = ?", execucaoId);
        return jdbc.update("DELETE FROM FEICAO_TRATADA WHERE exe_id = ?", execucaoId);
    }

    // O Oracle devolve NUMBER como BigDecimal, nunca como Integer.
    // O molde direto estoura em tempo de execucao -- e so quando a
    // tabela tem linha, que e o pior momento para descobrir.
    private static Integer inteiro(Object valor) {
        return valor == null ? null : ((Number) valor).intValue();
    }

    // Quatro casas: um centesimo de hectare e um metro quadrado, e
    // nenhuma fonte declara area com mais precisao que isso.
    private static double arredondar(double valor) {
        return Math.round(valor * 10_000d) / 10_000d;
    }
}