package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.MunicipioIndicadorResponse;
import br.com.fatec.georural.dto.response.MunicipioIndicadorResponse.Faixa;
import br.com.fatec.georural.dto.response.MunicipioIndicadorResponse.Linha;
import br.com.fatec.georural.dto.response.MunicipioIndicadorResponse.Resumo;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.CallableStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

// US#21. Carga da malha, atribuicao imovel -> municipio e o consolidado.
// A conta espacial mora no PKG_MUNICIPIO; aqui so ordenacao e faixas,
// que sao no maximo 399 linhas ja carregadas e dependem do sentido.
@Service
public class Municipios {

    private final JdbcTemplate jdbc;

    public Municipios(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int carregarMalha(String rodada, String camada) {
        return chamar("PKG_MUNICIPIO.carregar_malha", execucaoDa(rodada), camada);
    }

    public int atribuir(String rodada, String camada) {
        return chamar("PKG_MUNICIPIO.atribuir", execucaoDa(rodada), camada);
    }

    private int chamar(String funcao, Long execucaoId, String camada) {
        try {
            Long n = jdbc.execute((java.sql.Connection conexao) -> {
                try (CallableStatement cs = conexao.prepareCall("{ ? = call " + funcao + "(?,?) }")) {
                    cs.registerOutParameter(1, Types.NUMERIC);
                    cs.setLong(2, execucaoId);
                    cs.setString(3, camada);
                    cs.execute();
                    return cs.getLong(1);
                }
            });
            return n == null ? 0 : n.intValue();
        } catch (DataAccessException falha) {
            throw traduzir(falha);
        }
    }

    // Os codigos -20061 e -20062 do PKG_MUNICIPIO sao regra de negocio
    // com a frase pronta, nao defeito. Sem traduzir saem como 500.
    private static RuntimeException traduzir(DataAccessException falha) {
        if (falha.getMostSpecificCause() instanceof SQLException sql
                && sql.getErrorCode() >= 20060 && sql.getErrorCode() <= 20069) {
            String bruto = sql.getMessage() == null ? "" : sql.getMessage().split("\\R", 2)[0].trim();
            int doisPontos = bruto.indexOf(": ");
            return new RegraDeNegocioException(
                    doisPontos >= 0 ? bruto.substring(doisPontos + 2).trim() : bruto);
        }
        return falha;
    }

    private Long execucaoDa(String rodada) {
        var ids = jdbc.queryForList(
                "SELECT exe_id FROM EXECUCAO_PIPELINE WHERE exe_rodada = ?", Long.class, rodada);
        if (ids.isEmpty()) {
            throw new RegistroNaoEncontradoException("A rodada", rodada);
        }
        return ids.get(0);
    }

    private record Meta(String sigla, String nome, String sentido, String unidade,
                        Double escalaMin, Double escalaMax) {
        boolean maiorMelhor() {
            return "MAIOR_MELHOR".equals(sentido);
        }
    }

    private record Versao(Long id, String competencia, String situacao) {
    }

    private record Bruta(String codigoIbge, String nome, String uf, int imoveis,
                         Double mediaPct, Double somaHa, Double baseHa) {
    }

    public MunicipioIndicadorResponse consolidado(String sigla, Long versao, String ordenacao,
                                                  int quantasFaixas, boolean incluirSemDados) {
        String ind = sigla == null ? "" : sigla.trim().toUpperCase(Locale.ROOT);
        int nFaixas = Math.min(Math.max(quantasFaixas, 2), 9);
        String ordem = ordenacao == null || ordenacao.isBlank()
                ? "PIOR_PRIMEIRO" : ordenacao.trim().toUpperCase(Locale.ROOT);

        Meta meta = meta(ind);
        Versao v = versao(ind, versao);

        List<Bruta> brutas = jdbc.query("""
                SELECT m.mun_codigo_ibge, m.mun_nome, m.mun_uf,
                       COUNT(r.rin_id)                   AS imoveis,
                       ROUND(AVG(r.rin_valor_pct), 4)    AS media_pct,
                       ROUND(SUM(r.rin_valor_ha), 4)     AS soma_ha,
                       ROUND(SUM(r.rin_area_base_ha), 4) AS base_ha
                  FROM MUNICIPIO m
                  LEFT JOIN FEICAO_MUNICIPIO fm
                         ON fm.mun_id = m.mun_id AND fm.fmu_principal = 'S'
                  LEFT JOIN RESULTADO_INDICADOR r
                         ON r.fet_id = fm.fet_id AND r.ver_id = ?
                 GROUP BY m.mun_codigo_ibge, m.mun_nome, m.mun_uf
                 ORDER BY m.mun_nome
                """, (rs, i) -> new Bruta(
                        rs.getString("mun_codigo_ibge").trim(), rs.getString("mun_nome"),
                        rs.getString("mun_uf").trim(), rs.getInt("imoveis"),
                        numero(rs, "media_pct"), numero(rs, "soma_ha"), numero(rs, "base_ha")),
                v.id());
        // O recorte de versao fica no ON, nunca no WHERE: no WHERE ele
        // anularia o LEFT JOIN e os municipios sem resultado sumiriam da
        // lista -- e a US pede os 399, nao os que tem dado.

        List<Bruta> comDados = brutas.stream().filter(b -> b.imoveis() > 0).toList();
        List<Bruta> semDados = brutas.stream().filter(b -> b.imoveis() == 0).toList();

        List<Faixa> faixas = faixas(meta, comDados, nFaixas);
        List<Linha> linhas = montar(meta, comDados, semDados, faixas, ordem, incluirSemDados);

        Double minimo = comDados.stream().map(Bruta::mediaPct).filter(x -> x != null)
                .min(Double::compare).orElse(null);
        Double maximo = comDados.stream().map(Bruta::mediaPct).filter(x -> x != null)
                .max(Double::compare).orElse(null);
        Double media = comDados.isEmpty() ? null : arredondar(comDados.stream()
                .map(Bruta::mediaPct).filter(x -> x != null)
                .mapToDouble(Double::doubleValue).average().orElse(0));
        Double soma = arredondar(comDados.stream().map(Bruta::somaHa).filter(x -> x != null)
                .mapToDouble(Double::doubleValue).sum());

        return new MunicipioIndicadorResponse(
                meta.sigla(), meta.nome(), meta.sentido(), meta.unidade(),
                v.id(), v.competencia(), v.situacao(), ordem,
                meta.escalaMin() == null ? "DOS_DADOS" : "FIXA",
                faixas,
                new Resumo(brutas.size(), comDados.size(), semDados.size(),
                        minimo, maximo, media, soma),
                linhas);
    }

    private Meta meta(String ind) {
        var achadas = jdbc.query("""
                SELECT ind_sigla, ind_nome, ind_sentido, ind_unidade,
                       ind_escala_min, ind_escala_max
                  FROM INDICADOR WHERE ind_sigla = ?
                """, (rs, i) -> new Meta(rs.getString("ind_sigla"), rs.getString("ind_nome"),
                        rs.getString("ind_sentido"), rs.getString("ind_unidade"),
                        numero(rs, "ind_escala_min"), numero(rs, "ind_escala_max")), ind);
        if (achadas.isEmpty()) {
            throw new RegistroNaoEncontradoException("O indicador", ind);
        }
        return achadas.get(0);
    }

    private Versao versao(String ind, Long pedida) {
        String sql = pedida != null
                ? "SELECT ver_id, ver_competencia, ver_situacao, ver_indicador FROM VERSAO_RESULTADO WHERE ver_id = ?"
                : """
                  SELECT ver_id, ver_competencia, ver_situacao, ver_indicador FROM (
                      SELECT ver_id, ver_competencia, ver_situacao, ver_indicador,
                             ROW_NUMBER() OVER (ORDER BY ver_publicada_em DESC, ver_id DESC) AS ordem
                        FROM VERSAO_RESULTADO
                       WHERE ver_indicador = ? AND ver_situacao = 'PUBLICADA')
                   WHERE ordem = 1
                  """;
        var achadas = jdbc.query(sql, (rs, i) -> new Object[]{
                rs.getLong("ver_id"), rs.getString("ver_competencia"),
                rs.getString("ver_situacao"), rs.getString("ver_indicador")},
                pedida != null ? pedida : ind);

        if (achadas.isEmpty()) {
            throw new RegraDeNegocioException(pedida != null
                    ? "A versao " + pedida + " nao existe."
                    : "Nao ha versao publicada do " + ind
                      + ". Publique uma, ou informe a versao no parametro versao.");
        }
        Object[] a = achadas.get(0);
        if (pedida != null && !ind.equals(a[3])) {
            throw new RegraDeNegocioException("A versao " + pedida + " e do " + a[3]
                    + ", nao do " + ind + ".");
        }
        return new Versao((Long) a[0], (String) a[1], (String) a[2]);
    }

    // Escala fixa (0 a 100) mantem a legenda parada entre versoes.
    // Sem escala -- o IFC -- as faixas saem dos dados, e a resposta diz.
    private static List<Faixa> faixas(Meta meta, List<Bruta> comDados, int n) {
        double menor;
        double maior;
        if (meta.escalaMin() != null && meta.escalaMax() != null) {
            menor = meta.escalaMin();
            maior = meta.escalaMax();
        } else {
            menor = comDados.stream().map(Bruta::mediaPct).filter(x -> x != null)
                    .mapToDouble(Double::doubleValue).min().orElse(0);
            maior = comDados.stream().map(Bruta::mediaPct).filter(x -> x != null)
                    .mapToDouble(Double::doubleValue).max().orElse(1);
        }
        if (maior <= menor) {
            maior = menor + 1;
        }
        double largura = (maior - menor) / n;

        List<Faixa> faixas = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int ordem = k + 1;
            boolean ultima = ordem == n;
            double de = menor + largura * k;
            double ate = ultima ? maior : menor + largura * (k + 1);
            // Aqui o sentido vira numero: em MAIOR_MELHOR a faixa mais
            // baixa e a pior; em MENOR_MELHOR e a mais alta.
            int naQualidade = meta.maiorMelhor() ? ordem : n - ordem + 1;
            faixas.add(new Faixa(ordem, naQualidade, arredondar(de), arredondar(ate),
                    String.format(Locale.ROOT, ultima ? "%.1f a %.1f" : "%.1f a <%.1f", de, ate),
                    0L));
        }
        return faixas;
    }

    private static int indiceDaFaixa(List<Faixa> faixas, double valor) {
        for (Faixa f : faixas) {
            boolean ultima = f.ordem() == faixas.size();
            if (valor >= f.de() && (ultima ? valor <= f.ate() : valor < f.ate())) {
                return f.ordem();
            }
        }
        return valor < faixas.get(0).de() ? 1 : faixas.size();
    }

    private static List<Linha> montar(Meta meta, List<Bruta> comDados, List<Bruta> semDados,
                                      List<Faixa> faixas, String ordem, boolean incluirSemDados) {

        // PIOR_PRIMEIRO depende do sentido: em MAIOR_MELHOR o pior e o
        // menor valor; em MENOR_MELHOR e o maior. Trocar isso inverte a
        // tela inteira em quatro dos sete indicadores.
        Comparator<Bruta> doPiorAoMelhor = meta.maiorMelhor()
                ? Comparator.comparingDouble(b -> valor(b))
                : Comparator.comparingDouble((Bruta b) -> valor(b)).reversed();

        List<Bruta> porQualidade = new ArrayList<>(comDados);
        porQualidade.sort(doPiorAoMelhor.thenComparing(Bruta::nome));

        List<String> rankingPorCodigo = porQualidade.stream().map(Bruta::codigoIbge).toList();

        List<Bruta> exibidos = new ArrayList<>(comDados);
        switch (ordem) {
            case "MELHOR_PRIMEIRO" -> {
                exibidos = new ArrayList<>(porQualidade);
                java.util.Collections.reverse(exibidos);
            }
            case "NOME" -> exibidos.sort(Comparator.comparing(Bruta::nome));
            case "MAIOR_VALOR" -> exibidos.sort(
                    Comparator.comparingDouble((Bruta b) -> valor(b)).reversed().thenComparing(Bruta::nome));
            case "MENOR_VALOR" -> exibidos.sort(
                    Comparator.comparingDouble((Bruta b) -> valor(b)).thenComparing(Bruta::nome));
            default -> exibidos = new ArrayList<>(porQualidade);
        }

        List<Linha> linhas = new ArrayList<>();
        for (Bruta b : exibidos) {
            int faixa = indiceDaFaixa(faixas, valor(b));
            int naQualidade = faixas.get(faixa - 1).faixaNaQualidade();
            linhas.add(new Linha(rankingPorCodigo.indexOf(b.codigoIbge()) + 1,
                    b.codigoIbge(), b.nome(), b.uf(), b.imoveis(),
                    b.mediaPct(), b.somaHa(), b.baseHa(), faixa, naQualidade));
        }

        if (incluirSemDados) {
            List<Bruta> semOrdenados = new ArrayList<>(semDados);
            semOrdenados.sort(Comparator.comparing(Bruta::nome));
            for (Bruta b : semOrdenados) {
                linhas.add(new Linha(null, b.codigoIbge(), b.nome(), b.uf(), 0,
                        null, null, null, null, null));
            }
        }

        // A contagem por faixa so pode sair depois de cada municipio ter
        // a sua -- recontar no front daria outro numero no dia em que a
        // regra de borda mudasse.
        for (int k = 0; k < faixas.size(); k++) {
            Faixa f = faixas.get(k);
            final int ordemDaFaixa = f.ordem();
            long quantos = linhas.stream()
                    .filter(l -> l.faixa() != null && l.faixa() == ordemDaFaixa).count();
            faixas.set(k, new Faixa(f.ordem(), f.faixaNaQualidade(), f.de(), f.ate(),
                    f.rotulo(), quantos));
        }
        return linhas;
    }

    private static double valor(Bruta b) {
        return b.mediaPct() == null ? 0 : b.mediaPct();
    }

    private static Double arredondar(Double v) {
        return v == null ? null : BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }

    private static Double numero(ResultSet rs, String coluna) throws SQLException {
        BigDecimal v = rs.getBigDecimal(coluna);
        return v == null ? null : v.doubleValue();
    }
}