package br.com.fatec.georural.service;

import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.sql.Clob;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;

// US#27: baixar os resultados de uma versao publicada em CSV, JSON ou
// GeoJSON. Escreve direto no fluxo da resposta, lendo do cursor: versao
// com muitos imoveis nao e montada em memoria antes de sair.
@Service
public class ExportacaoDeVersao {

    private final JdbcTemplate jdbc;

    public ExportacaoDeVersao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Versao(Long id, String indicador, String competencia, String situacao) {
    }

    // So versao PUBLICADA. Baixar um numero que ainda pode mudar e a
    // origem de planilha divergente -- e a US pede "de uma versao
    // publicada", nao de qualquer uma.
    public Versao exigirPublicada(Long versaoId) {
        List<Versao> achadas = jdbc.query("""
                SELECT ver_id, ver_indicador, ver_competencia, ver_situacao
                  FROM VERSAO_RESULTADO WHERE ver_id = ?
                """, (rs, i) -> new Versao(rs.getLong("ver_id"), rs.getString("ver_indicador"),
                        rs.getString("ver_competencia"), rs.getString("ver_situacao")),
                versaoId);

        if (achadas.isEmpty()) {
            throw new RegistroNaoEncontradoException("A versao", versaoId);
        }
        Versao v = achadas.get(0);
        if (!"PUBLICADA".equals(v.situacao())) {
            throw new RegraDeNegocioException("A versao " + versaoId + " esta " + v.situacao()
                    + ". So versao publicada pode ser baixada: o numero de uma versao"
                    + " CALCULADA ainda pode mudar, e planilha baixada dela fica"
                    + " divergindo do que a plataforma mostra.");
        }
        return v;
    }

    private static final String RESULTADOS = """
            SELECT r.rin_identificador, r.rin_area_base_ha, r.rin_valor_ha,
                   r.rin_valor_pct, r.rin_ocorrencias,
                   JSON_VALUE(f.fet_atributos, '$.municipio') AS municipio
              FROM RESULTADO_INDICADOR r
              JOIN FEICAO_TRATADA f ON f.fet_id = r.fet_id
             WHERE r.ver_id = ?
             ORDER BY r.rin_identificador, r.rin_id
            """;

    public void csv(Long versaoId, char separador, OutputStream fluxo) {
        escrever(fluxo, saida -> {
            // BOM: sem ele o Excel abre UTF-8 como ANSI e todo acento
            // vira mojibake na tela do analista.
            saida.escrever("\ufeff");
            saida.escrever(cabecalhoCsv(separador));
            jdbc.query(RESULTADOS, rs -> {
                saida.escrever(linhaCsv(rs, separador));
            }, versaoId);
        });
    }

    public void json(Long versaoId, Versao versao, OutputStream fluxo) {
        escrever(fluxo, saida -> {
            saida.escrever("{\"versao\":" + versao.id()
                    + ",\"indicador\":\"" + versao.indicador()
                    + "\",\"competencia\":\"" + versao.competencia()
                    + "\",\"resultados\":[");
            Contador vistos = new Contador();
            jdbc.query(RESULTADOS, rs -> {
                if (vistos.quantos++ > 0) {
                    saida.escrever(",");
                }
                saida.escrever("{\"imovel\":" + texto(rs.getString("rin_identificador"))
                        + ",\"municipio\":" + texto(rs.getString("municipio"))
                        + ",\"areaBaseHa\":" + rs.getBigDecimal("rin_area_base_ha")
                        + ",\"valorHa\":" + rs.getBigDecimal("rin_valor_ha")
                        + ",\"valorPct\":" + rs.getBigDecimal("rin_valor_pct")
                        + ",\"ocorrencias\":" + rs.getInt("rin_ocorrencias") + "}");
            }, versaoId);
            saida.escrever("]}");
        });
    }

    public void geojson(Long versaoId, Versao versao, OutputStream fluxo) {
        escrever(fluxo, saida -> {
            saida.escrever("{\"type\":\"FeatureCollection\",\"name\":\""
                    + versao.indicador() + "-" + versao.competencia() + "\",\"features\":[");
            Contador vistos = new Contador();
            jdbc.query("""
                    SELECT r.rin_identificador, r.rin_area_base_ha, r.rin_valor_ha,
                           r.rin_valor_pct, r.rin_ocorrencias,
                           JSON_VALUE(f.fet_atributos, '$.municipio') AS municipio,
                           SDO_UTIL.TO_GEOJSON(f.fet_geom) AS geom
                      FROM RESULTADO_INDICADOR r
                      JOIN FEICAO_TRATADA f ON f.fet_id = r.fet_id
                     WHERE r.ver_id = ?
                     ORDER BY r.rin_identificador, r.rin_id
                    """, rs -> {
                if (vistos.quantos++ > 0) {
                    saida.escrever(",");
                }
                saida.escrever("{\"type\":\"Feature\",\"properties\":{\"imovel\":"
                        + texto(rs.getString("rin_identificador"))
                        + ",\"municipio\":" + texto(rs.getString("municipio"))
                        + ",\"indicador\":\"" + versao.indicador() + "\""
                        + ",\"areaBaseHa\":" + rs.getBigDecimal("rin_area_base_ha")
                        + ",\"valorHa\":" + rs.getBigDecimal("rin_valor_ha")
                        + ",\"valorPct\":" + rs.getBigDecimal("rin_valor_pct")
                        + ",\"ocorrencias\":" + rs.getInt("rin_ocorrencias")
                        + "},\"geometry\":");
                // A geometria sai como CLOB e pode ser grande. Copiada
                // pelo fluxo, nunca por getString -- um poligono do CAR
                // com milhares de vertices nao cabe confortavelmente numa
                // String so.
                copiar(rs.getClob("geom"), saida);
                saida.escrever("}");
            }, versaoId);
            saida.escrever("]}");
        });
    }

    private static final class Contador {
        private int quantos;
    }

    // O RowCallbackHandler do Spring declara so SQLException, entao
    // nenhuma escrita dentro do laco pode deixar IOException escapar.
    // Esta casca converte uma vez e o laco fica sem excecao verificada.
    private static final class Saida {

        private final Writer writer;

        private Saida(Writer writer) {
            this.writer = writer;
        }

        private void escrever(String texto) {
            try {
                writer.write(texto);
            } catch (IOException falha) {
                throw new UncheckedIOException(falha);
            }
        }

        private void copiar(Reader leitor) {
            try (Reader fonte = leitor) {
                char[] balde = new char[8192];
                int lidos;
                while ((lidos = fonte.read(balde)) != -1) {
                    writer.write(balde, 0, lidos);
                }
            } catch (IOException falha) {
                throw new UncheckedIOException(falha);
            }
        }

        private void descarregar() {
            try {
                writer.flush();
            } catch (IOException falha) {
                throw new UncheckedIOException(falha);
            }
        }
    }

    private static void escrever(OutputStream fluxo, Consumer<Saida> corpo) {
        Saida saida = new Saida(new OutputStreamWriter(fluxo, StandardCharsets.UTF_8));
        corpo.accept(saida);
        saida.descarregar();
    }

    private static void copiar(Clob clob, Saida saida) throws SQLException {
        if (clob == null) {
            saida.escrever("null");
            return;
        }
        saida.copiar(clob.getCharacterStream());
    }

    private static String cabecalhoCsv(char s) {
        return "imovel" + s + "municipio" + s + "area_base_ha" + s + "valor_ha" + s
                + "valor_pct" + s + "ocorrencias\n";
    }

    private static String linhaCsv(ResultSet rs, char s) throws SQLException {
        return campo(rs.getString("rin_identificador"), s) + s
                + campo(rs.getString("municipio"), s) + s
                + rs.getBigDecimal("rin_area_base_ha") + s
                + rs.getBigDecimal("rin_valor_ha") + s
                + rs.getBigDecimal("rin_valor_pct") + s
                + rs.getInt("rin_ocorrencias") + "\n";
    }

    // Nome de municipio e tema do CAR tem acento, espaco e virgula.
    private static String campo(String valor, char separador) {
        if (valor == null) {
            return "";
        }
        if (valor.indexOf(separador) >= 0 || valor.indexOf('"') >= 0
                || valor.indexOf('\n') >= 0) {
            return '"' + valor.replace("\"", "\"\"") + '"';
        }
        return valor;
    }

    private static String texto(String valor) {
        if (valor == null) {
            return "null";
        }
        return '"' + valor.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}