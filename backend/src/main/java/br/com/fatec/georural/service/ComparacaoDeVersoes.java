package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.ComparacaoResponse;
import br.com.fatec.georural.dto.response.ComparacaoResponse.ImovelComparado;
import br.com.fatec.georural.dto.response.ComparacaoResponse.InsumoComparado;
import br.com.fatec.georural.dto.response.ComparacaoResponse.ParametroComparado;
import br.com.fatec.georural.dto.response.ComparacaoResponse.RegraComparada;
import br.com.fatec.georural.dto.response.ComparacaoResponse.Resumo;
import br.com.fatec.georural.dto.response.VersaoResponse;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// US#19. Le duas versoes publicadas do mesmo indicador e diz o que mudou
// e por que. Nenhuma conta nova: tudo ja esta gravado.
@Service
public class ComparacaoDeVersoes {

    // Todo valor gravado pelos pacotes e ROUND(...,4), entao diferenca
    // abaixo disto e ruido de ponto flutuante e nao mudanca de
    // indicador. E a mesma tolerancia da PKG_CALCULO.qualidade.
    private static final double TOLERANCIA = 0.0001;

    private final JdbcTemplate jdbc;
    private final Indicadores indicadores;

    public ComparacaoDeVersoes(JdbcTemplate jdbc, Indicadores indicadores) {
        this.jdbc = jdbc;
        this.indicadores = indicadores;
    }

    public ComparacaoResponse comparar(Long idA, Long idB) {
        if (idA.equals(idB)) {
            throw new RegraDeNegocioException("Comparar a versao " + idA
                    + " com ela mesma nao diz nada. Informe duas versoes diferentes.");
        }

        VersaoResponse a = indicadores.versao(idA)
                .orElseThrow(() -> new RegistroNaoEncontradoException("A versao", idA));
        VersaoResponse b = indicadores.versao(idB)
                .orElseThrow(() -> new RegistroNaoEncontradoException("A versao", idB));

        exigirPublicada(a);
        exigirPublicada(b);

        if (!a.indicador().equals(b.indicador())) {
            throw new RegraDeNegocioException("A versao " + idA + " e do " + a.indicador()
                    + " e a versao " + idB + " e do " + b.indicador()
                    + ". So faz sentido comparar duas versoes do mesmo indicador.");
        }

        RegraComparada regra = new RegraComparada(
                !a.regraId().equals(b.regraId()),
                a.regraId(), b.regraId(), a.regraVersao(), b.regraVersao(),
                descricaoDaRegra(a.regraId()), descricaoDaRegra(b.regraId()));

        List<ParametroComparado> parametros = parametros(a.regraId(), b.regraId());
        List<InsumoComparado> insumos = insumos(idA, idB);
        List<ImovelComparado> imoveis = imoveis(idA, idB);
        Resumo resumo = resumir(imoveis);

        // A unica comparacao que nao faz sentido: dois conjuntos de
        // imoveis disjuntos. Sai daqui, da propria interseccao vazia --
        // nao de uma regra sobre arquivo.
        if (resumo.emComum() == 0) {
            throw new RegraDeNegocioException("As versoes " + idA + " e " + idB
                    + " nao tem nenhum imovel em comum, entao nao ha o que comparar."
                    + " A comparacao de indicador e por imovel: as duas versoes precisam"
                    + " falar de pelo menos um mesmo imovel.");
        }

        return new ComparacaoResponse(a, b,
                motivos(a, b, regra, parametros, insumos, resumo),
                regra, parametros, insumos, resumo, imoveis);
    }

    private static void exigirPublicada(VersaoResponse v) {
        if (!"PUBLICADA".equals(v.situacao())) {
            throw new RegraDeNegocioException("A versao " + v.id() + " esta " + v.situacao()
                    + ". A comparacao e entre versoes PUBLICADAS: so o numero congelado e"
                    + " comparavel, porque o de uma versao CALCULADA ainda pode mudar.");
        }
    }

    private static List<String> motivos(VersaoResponse a, VersaoResponse b,
                                        RegraComparada regra,
                                        List<ParametroComparado> parametros,
                                        List<InsumoComparado> insumos,
                                        Resumo resumo) {
        List<String> motivos = new ArrayList<>();
        if (regra.mudou()) {
            motivos.add("REGRA");
        }
        if (parametros.stream().anyMatch(p -> !"IGUAL".equals(p.situacao()))) {
            motivos.add("PARAMETRO");
        }
        if (insumos.stream().anyMatch(i -> !"IGUAL".equals(i.situacao()))) {
            motivos.add("DADO_DE_ORIGEM");
        }
        if (!a.competencia().equals(b.competencia())) {
            motivos.add("COMPETENCIA");
        }
        // Numero mudou e nada na linhagem explica. Nao e detalhe: ou a
        // zona tratada da execucao foi refeita antes de publicar, ou o
        // resultado foi alterado fora do caminho. O auditor tem que ver.
        if (motivos.isEmpty() && resumo.alterou() > 0) {
            motivos.add("SEM_EXPLICACAO_NA_LINHAGEM");
        }
        if (motivos.isEmpty()) {
            motivos.add("NADA_MUDOU");
        }
        return motivos;
    }

    private String descricaoDaRegra(Long recId) {
        return jdbc.queryForObject(
                "SELECT rec_descricao FROM REGRA_CALCULO WHERE rec_id = ?", String.class, recId);
    }

    private List<ParametroComparado> parametros(Long recA, Long recB) {
        return jdbc.query("""
                SELECT NVL(a.par_chave, b.par_chave)     AS chave,
                       a.par_valor                       AS valor_a,
                       b.par_valor                       AS valor_b,
                       NVL(a.par_unidade, b.par_unidade) AS unidade
                  FROM (SELECT par_chave, par_valor, par_unidade
                          FROM PARAMETRO_REGRA WHERE rec_id = ?) a
                  FULL OUTER JOIN (SELECT par_chave, par_valor, par_unidade
                          FROM PARAMETRO_REGRA WHERE rec_id = ?) b
                    ON b.par_chave = a.par_chave
                 ORDER BY 1
                """, (rs, i) -> {
            String va = rs.getString("valor_a");
            String vb = rs.getString("valor_b");
            String situacao = va == null ? "SO_EM_B"
                    : vb == null ? "SO_EM_A"
                    : va.equals(vb) ? "IGUAL" : "ALTEROU";
            return new ParametroComparado(rs.getString("chave"), situacao, va, vb,
                    rs.getString("unidade"));
        }, recA, recB);
    }

    private record Insumo(String papel, String rodada, String camada, int feicoes,
                          String arquivo, String hash) {
    }

    private List<InsumoComparado> insumos(Long idA, Long idB) {
        Map<String, Insumo> ladoA = insumosDe(idA);
        Map<String, Insumo> ladoB = insumosDe(idB);

        List<String> papeis = new ArrayList<>(ladoA.keySet());
        for (String p : ladoB.keySet()) {
            if (!papeis.contains(p)) {
                papeis.add(p);
            }
        }
        papeis.sort(String::compareTo);

        List<InsumoComparado> comparados = new ArrayList<>();
        for (String papel : papeis) {
            Insumo ia = ladoA.get(papel);
            Insumo ib = ladoB.get(papel);
            String situacao = ia == null ? "SO_EM_B"
                    : ib == null ? "SO_EM_A"
                    : mesmoInsumo(ia, ib) ? "IGUAL" : "ALTEROU";
            comparados.add(new InsumoComparado(papel, situacao,
                    ia == null ? null : ia.rodada(), ib == null ? null : ib.rodada(),
                    ia == null ? null : ia.camada(), ib == null ? null : ib.camada(),
                    ia == null ? null : ia.feicoes(), ib == null ? null : ib.feicoes(),
                    ia == null ? null : ia.arquivo(), ib == null ? null : ib.arquivo(),
                    ia == null ? null : ia.hash(), ib == null ? null : ib.hash()));
        }
        return comparados;
    }

    // Compara pelo HASH do arquivo, nao pela rodada. O mesmo arquivo
    // reingerido numa competencia nova gera outra rodada e outro arq_id,
    // mas os bytes sao os mesmos -- e para o indicador e o que importa.
    private static boolean mesmoInsumo(Insumo a, Insumo b) {
        return a.hash().equals(b.hash())
                && a.camada().equals(b.camada())
                && a.feicoes() == b.feicoes();
    }

    private Map<String, Insumo> insumosDe(Long versaoId) {
        List<Insumo> lista = jdbc.query("""
                SELECT i.vin_papel, e.exe_rodada, i.vin_camada, i.vin_feicoes,
                       q.arq_nome_original, q.arq_hash
                  FROM VERSAO_INSUMO i
                  JOIN EXECUCAO_PIPELINE e ON e.exe_id = i.exe_id
                  JOIN ARQUIVO_BRUTO q     ON q.arq_id = e.arq_id
                 WHERE i.ver_id = ?
                 ORDER BY i.vin_papel
                """, (rs, i) -> new Insumo(
                        rs.getString("vin_papel"), rs.getString("exe_rodada"),
                        rs.getString("vin_camada"), rs.getInt("vin_feicoes"),
                        rs.getString("arq_nome_original"), rs.getString("arq_hash")),
                versaoId);

        Map<String, Insumo> porPapel = new LinkedHashMap<>();
        for (Insumo i : lista) {
            porPapel.put(i.papel(), i);
        }
        return porPapel;
    }

    // FULL OUTER JOIN pelo identificador: imovel que so existe de um lado
    // tem que aparecer, nao sumir. O GROUP BY e a defesa contra versao
    // com o mesmo identificador em mais de uma linha -- sem ele o join
    // viraria produto cartesiano e inventaria variacao.
    private List<ImovelComparado> imoveis(Long idA, Long idB) {
        return jdbc.query("""
                WITH a AS (
                    SELECT NVL(rin_identificador, '-') AS ident, COUNT(*) AS linhas,
                           MIN(rin_area_base_ha) AS base, MIN(rin_valor_ha) AS ha,
                           MIN(rin_valor_pct) AS pct, MIN(rin_ocorrencias) AS oco
                      FROM RESULTADO_INDICADOR WHERE ver_id = ?
                     GROUP BY NVL(rin_identificador, '-')),
                b AS (
                    SELECT NVL(rin_identificador, '-') AS ident, COUNT(*) AS linhas,
                           MIN(rin_area_base_ha) AS base, MIN(rin_valor_ha) AS ha,
                           MIN(rin_valor_pct) AS pct, MIN(rin_ocorrencias) AS oco
                      FROM RESULTADO_INDICADOR WHERE ver_id = ?
                     GROUP BY NVL(rin_identificador, '-'))
                SELECT NVL(a.ident, b.ident) AS ident,
                       a.linhas AS linhas_a, b.linhas AS linhas_b,
                       a.base AS base_a, b.base AS base_b,
                       a.ha   AS ha_a,   b.ha   AS ha_b,
                       a.pct  AS pct_a,  b.pct  AS pct_b,
                       a.oco  AS oco_a,  b.oco  AS oco_b
                  FROM a FULL OUTER JOIN b ON b.ident = a.ident
                 ORDER BY 1
                """, (rs, i) -> montar(rs), idA, idB);
    }

    private static ImovelComparado montar(ResultSet rs) throws SQLException {
        Integer linhasA = inteiro(rs, "linhas_a");
        Integer linhasB = inteiro(rs, "linhas_b");
        Double haA = numero(rs, "ha_a");
        Double haB = numero(rs, "ha_b");
        Double pctA = numero(rs, "pct_a");
        Double pctB = numero(rs, "pct_b");
        Integer ocoA = inteiro(rs, "oco_a");
        Integer ocoB = inteiro(rs, "oco_b");

        String situacao;
        if (linhasA == null) {
            situacao = "ENTROU";
        } else if (linhasB == null) {
            situacao = "SAIU";
        } else if (linhasA > 1 || linhasB > 1) {
            situacao = "AMBIGUO";
        } else if (perto(haA, haB) && perto(pctA, pctB)
                && java.util.Objects.equals(ocoA, ocoB)) {
            situacao = "IGUAL";
        } else {
            situacao = "ALTEROU";
        }

        boolean comparavel = "IGUAL".equals(situacao) || "ALTEROU".equals(situacao);
        return new ImovelComparado(rs.getString("ident"), situacao, linhasA, linhasB,
                numero(rs, "base_a"), numero(rs, "base_b"),
                haA, haB, comparavel ? arredondar(haB - haA) : null,
                pctA, pctB, comparavel ? arredondar(pctB - pctA) : null,
                ocoA, ocoB);
    }

    private static Resumo resumir(List<ImovelComparado> imoveis) {
        int alterou = 0;
        int igual = 0;
        int entrou = 0;
        int saiu = 0;
        int ambiguo = 0;
        Double maior = null;
        String imovelDaMaior = null;

        for (ImovelComparado im : imoveis) {
            switch (im.situacao()) {
                case "ALTEROU" -> alterou++;
                case "IGUAL" -> igual++;
                case "ENTROU" -> entrou++;
                case "SAIU" -> saiu++;
                default -> ambiguo++;
            }
            if (im.deltaHa() != null
                    && (maior == null || Math.abs(im.deltaHa()) > Math.abs(maior))) {
                maior = im.deltaHa();
                imovelDaMaior = im.identificador();
            }
        }
        return new Resumo(alterou + igual, alterou, igual, entrou, saiu, ambiguo,
                maior, imovelDaMaior);
    }

    private static boolean perto(Double x, Double y) {
        if (x == null || y == null) {
            return x == null && y == null;
        }
        return Math.abs(x - y) <= TOLERANCIA;
    }

    private static Double arredondar(double v) {
        return BigDecimal.valueOf(v).setScale(4, java.math.RoundingMode.HALF_UP).doubleValue();
    }

    // NUMBER do Oracle chega como BigDecimal e pode vir nulo no lado que
    // nao tem o imovel. getDouble devolveria 0.0 e o imovel ausente
    // viraria "valor zero", que e outra coisa.
    private static Double numero(ResultSet rs, String coluna) throws SQLException {
        BigDecimal v = rs.getBigDecimal(coluna);
        return v == null ? null : v.doubleValue();
    }

    private static Integer inteiro(ResultSet rs, String coluna) throws SQLException {
        BigDecimal v = rs.getBigDecimal(coluna);
        return v == null ? null : v.intValue();
    }
}