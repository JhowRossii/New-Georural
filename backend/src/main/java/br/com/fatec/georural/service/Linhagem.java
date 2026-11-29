package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.LinhagemResponse;
import br.com.fatec.georural.dto.response.LinhagemResponse.Arquivo;
import br.com.fatec.georural.dto.response.LinhagemResponse.Conjunto;
import br.com.fatec.georural.dto.response.LinhagemResponse.Etapa;
import br.com.fatec.georural.dto.response.LinhagemResponse.Execucao;
import br.com.fatec.georural.dto.response.LinhagemResponse.Fonte;
import br.com.fatec.georural.dto.response.LinhagemResponse.Parametro;
import br.com.fatec.georural.dto.response.LinhagemResponse.Regra;
import br.com.fatec.georural.dto.response.VersaoResponse;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// US#17. A linhagem de uma versao, lida dos elos que ja existem.
@Service
public class Linhagem {

    private final JdbcTemplate jdbc;
    private final Indicadores indicadores;

    public Linhagem(JdbcTemplate jdbc, Indicadores indicadores) {
        this.jdbc = jdbc;
        this.indicadores = indicadores;
    }

    public LinhagemResponse de(Long versaoId) {
        VersaoResponse versao = indicadores.versao(versaoId)
                .orElseThrow(() -> new RegistroNaoEncontradoException("A versao", versaoId));

        Regra regra = jdbc.queryForObject("""
                SELECT rec_id, rec_indicador, rec_versao, rec_descricao, rec_situacao,
                       rec_vigente_de, rec_criada_em
                  FROM REGRA_CALCULO WHERE rec_id = ?
                """, (rs, i) -> new Regra(
                        rs.getLong("rec_id"), rs.getString("rec_indicador"),
                        rs.getInt("rec_versao"), rs.getString("rec_descricao"),
                        rs.getString("rec_situacao"),
                        rs.getDate("rec_vigente_de") == null
                                ? null : rs.getDate("rec_vigente_de").toLocalDate(),
                        instante(rs, "rec_criada_em")),
                versao.regraId());

        List<Parametro> parametros = jdbc.query("""
                SELECT par_chave, par_valor, par_unidade, par_descricao
                  FROM PARAMETRO_REGRA WHERE rec_id = ? ORDER BY par_chave
                """, (rs, i) -> new Parametro(
                        rs.getString("par_chave"), rs.getString("par_valor"),
                        rs.getString("par_unidade"), rs.getString("par_descricao")),
                versao.regraId());

        return new LinhagemResponse(versao, regra, parametros, insumos(versaoId));
    }

    private List<LinhagemResponse.Insumo> insumos(Long versaoId) {
        // As etapas de todas as execucoes saem numa consulta so e sao
        // agrupadas aqui. Buscar etapa dentro do RowMapper do insumo
        // abriria um cursor por linha, com o de fora ainda aberto.
        Map<Long, List<Etapa>> etapas = etapasPorExecucao(versaoId);

        return jdbc.query("""
                SELECT i.vin_papel, i.vin_camada, i.vin_feicoes,
                       e.exe_id, e.exe_rodada, e.exe_aberta_em, e.exe_encerrada_em,
                       q.arq_id, q.arq_nome_original, q.arq_hash, q.arq_tamanho_bytes,
                       q.arq_competencia, q.arq_chave_objeto, q.arq_recebido_em,
                       c.con_id, c.con_nome, c.con_srs, t.tip_codigo,
                       f.fon_id, f.fon_nome, f.fon_sigla, f.fon_esfera, f.fon_url
                  FROM VERSAO_INSUMO i
                  JOIN EXECUCAO_PIPELINE e ON e.exe_id = i.exe_id
                  JOIN ARQUIVO_BRUTO q     ON q.arq_id = e.arq_id
                  JOIN CONJUNTO_DADOS c    ON c.con_id = q.con_id
                  JOIN TIPO_CONJUNTO t     ON t.tip_id = c.tip_id
                  JOIN FONTE_DO_DADO f     ON f.fon_id = c.fon_id
                 WHERE i.ver_id = ?
                 ORDER BY i.vin_papel
                """, (rs, i) -> {
            Fonte fonte = new Fonte(rs.getLong("fon_id"), rs.getString("fon_nome"),
                    rs.getString("fon_sigla"), rs.getString("fon_esfera"),
                    rs.getString("fon_url"));
            Conjunto conjunto = new Conjunto(rs.getLong("con_id"), rs.getString("con_nome"),
                    rs.getString("tip_codigo"), rs.getInt("con_srs"), fonte);
            Arquivo arquivo = new Arquivo(rs.getLong("arq_id"),
                    rs.getString("arq_nome_original"), rs.getString("arq_hash"),
                    rs.getLong("arq_tamanho_bytes"), rs.getString("arq_competencia"),
                    rs.getString("arq_chave_objeto"), instante(rs, "arq_recebido_em"),
                    conjunto);
            long exeId = rs.getLong("exe_id");
            Execucao execucao = new Execucao(exeId, rs.getString("exe_rodada"),
                    instante(rs, "exe_aberta_em"), instante(rs, "exe_encerrada_em"),
                    etapas.getOrDefault(exeId, List.of()), arquivo);
            return new LinhagemResponse.Insumo(rs.getString("vin_papel"),
                    rs.getString("vin_camada"), rs.getInt("vin_feicoes"), execucao);
        }, versaoId);
    }

    private record EtapaDaExecucao(Long exeId, Etapa etapa) {
    }

    private Map<Long, List<Etapa>> etapasPorExecucao(Long versaoId) {
        List<EtapaDaExecucao> lista = jdbc.query("""
                SELECT t.exe_id, t.eta_nome, t.eta_tentativa, t.eta_situacao,
                       t.eta_mensagem, t.eta_iniciada_em, t.eta_encerrada_em
                  FROM ETAPA_EXECUCAO t
                 WHERE t.exe_id IN (SELECT exe_id FROM VERSAO_INSUMO WHERE ver_id = ?)
                 ORDER BY t.exe_id, t.eta_iniciada_em, t.eta_tentativa
                """, (rs, i) -> new EtapaDaExecucao(rs.getLong("exe_id"), new Etapa(
                        rs.getString("eta_nome"), rs.getInt("eta_tentativa"),
                        rs.getString("eta_situacao"), rs.getString("eta_mensagem"),
                        instante(rs, "eta_iniciada_em"), instante(rs, "eta_encerrada_em"))),
                versaoId);

        Map<Long, List<Etapa>> mapa = new LinkedHashMap<>();
        for (EtapaDaExecucao e : lista) {
            mapa.computeIfAbsent(e.exeId(), k -> new ArrayList<>()).add(e.etapa());
        }
        return mapa;
    }

    private static Instant instante(ResultSet rs, String coluna) throws SQLException {
        Timestamp t = rs.getTimestamp(coluna);
        return t == null ? null : t.toInstant();
    }
}