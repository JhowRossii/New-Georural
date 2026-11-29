package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.request.CalculoAmbientalRequest;
import br.com.fatec.georural.dto.response.VersaoResponse;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.CallableStatement;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

// A porta entre o Java e o PKG_INDICADORES -- ICV, IRL, ISAP, IDESMAT,
// IFC e IAPP. O IAE tem a sua propria, a Indicadores, porque mora no
// PKG_CALCULO junto da maquina de versao e publicacao.
//
// Duas portas para dois pacotes, nao duas portas para o mesmo. Nenhuma
// conta de area acontece aqui: o calculo mora junto da geometria.
@Service
public class IndicadoresAmbientais {

    private static final Logger log = LoggerFactory.getLogger(IndicadoresAmbientais.class);

    private final JdbcTemplate jdbc;
    private final Rodadas rodadas;
    private final Indicadores indicadores;

    public IndicadoresAmbientais(JdbcTemplate jdbc, Rodadas rodadas, Indicadores indicadores) {
        this.jdbc = jdbc;
        this.rodadas = rodadas;
        this.indicadores = indicadores;
    }

    // A etapa CALCULO de qualquer um dos seis. Abre e fecha tentativa na
    // ETAPA_EXECUCAO igual ao IAE -- e o que permite ao Airflow, no marco
    // 6, reexecutar so a que falhou.
    public VersaoResponse calcular(String sigla, String rodada,
                                   CalculoAmbientalRequest pedido, Long usuarioId) {

        String alvo = sigla == null ? "" : sigla.toUpperCase(Locale.ROOT);
        String camadaImovel = pedido.camadaImovelOuPadrao();
        String rodadaInsumo = pedido.rodadaInsumo();
        String camadaInsumo = pedido.camadaInsumo();
        String filtroTema = pedido.filtroTema();
        String competencia = pedido.competencia();
        LocalDate de = pedido.de();
        LocalDate ate = pedido.ate();
        var dados = rodadas.dadosDaEtapa(rodada);
        var execucaoInsumo = rodadas.exigir(rodadaInsumo);
        var etapa = rodadas.iniciar(rodada, Etapa.CALCULO);

        try {
            Long versaoId = switch (alvo) {
                // O filtro do ICV nunca vai nulo: a chamada tem sete
                // placeholders e um nulo aqui ligaria so seis.
                case "ICV" -> chamar("PKG_INDICADORES.calcular_icv(?,?,?,?,?,?,?)",
                        dados.execucaoId(), camadaImovel, execucaoInsumo.getId(), camadaInsumo,
                        (filtroTema == null || filtroTema.isBlank()) ? "REMANESCENTE" : filtroTema,
                        null, null, competencia, usuarioId);
                case "IRL" -> chamar("PKG_INDICADORES.calcular_irl(?,?,?,?,?,?)",
                        dados.execucaoId(), camadaImovel, execucaoInsumo.getId(), camadaInsumo,
                        null, null, null, competencia, usuarioId);
                case "ISAP" -> chamar("PKG_INDICADORES.calcular_isap(?,?,?,?,?,?)",
                        dados.execucaoId(), camadaImovel, execucaoInsumo.getId(), camadaInsumo,
                        null, null, null, competencia, usuarioId);
                case "IDESMAT" -> chamar("PKG_INDICADORES.calcular_idesmat(?,?,?,?,?,?)",
                        dados.execucaoId(), camadaImovel, execucaoInsumo.getId(), camadaInsumo,
                        null, null, null, competencia, usuarioId);
                case "IFC" -> chamar("PKG_INDICADORES.calcular_ifc(?,?,?,?,?,?,?,?)",
                        dados.execucaoId(), camadaImovel, execucaoInsumo.getId(), camadaInsumo,
                        null, de, ate, competencia, usuarioId);
                // O IAPP tem chamada propria porque cruza TRES camadas e
                // dois filtros: encaixar isso no chamar() generico so
                // deixaria a contagem de "?" mais fragil do que ja e.
                case "IAPP" -> chamarIapp(dados.execucaoId(), camadaImovel,
                        execucaoInsumo.getId(), camadaInsumo, filtroTema,
                        rodadas.exigir(pedido.rodadaVegetacaoOuPadrao()).getId(),
                        pedido.camadaVegetacaoOuPadrao(), pedido.filtroVegetacao(),
                        competencia, usuarioId);
                default -> throw new RegraDeNegocioException(
                        "Indicador \"" + sigla + "\" nao e calculado por esta rota. "
                        + "Aceita ICV, IRL, ISAP, IDESMAT, IFC e IAPP; o IAE tem rota propria.");
            };

            var versao = indicadores.versao(versaoId).orElseThrow(() ->
                    new RegraDeNegocioException("A versao foi calculada mas nao voltou do banco."));

            var retrato = new LinkedHashMap<String, Object>();
            retrato.put("versaoId", versao.id());
            retrato.put("indicador", versao.indicador());
            retrato.put("registros", versao.registros());
            retrato.put("hash", versao.hash());
            retrato.put("camadaImovel", camadaImovel);
            retrato.put("camadaInsumo", camadaInsumo);
            retrato.put("rodadaInsumo", rodadaInsumo);

            rodadas.concluir(etapa.getId(), SituacaoEtapa.CONCLUIDA,
                    alvo + " calculado para " + versao.registros() + " imovel(is). Versao "
                    + versao.id() + ", ainda nao publicada.", retrato);
            return versao;

        } catch (RuntimeException falha) {
            log.error("Falha ao calcular o {} da rodada {}: {}", alvo, rodada, falha.toString(), falha);
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    mensagemDe(falha), Map.of("calculado", false));
            throw falha;
        }
    }

    // Um unico ponto de chamada para as cinco funcoes. Os argumentos que
    // o indicador nao usa chegam nulos e nao sao ligados -- a contagem de
    // "?" na chamada e quem manda.
    private Long chamar(String chamada, Long exeImovel, String camadaImovel,
                        Long exeInsumo, String camadaInsumo, String filtroTema,
                        LocalDate de, LocalDate ate, String competencia, Long usuarioId) {
        try {
            return jdbc.execute((java.sql.Connection conexao) -> {
                try (CallableStatement cs = conexao.prepareCall("{ ? = call " + chamada + " }")) {
                    int i = 1;
                    cs.registerOutParameter(i++, Types.NUMERIC);
                    cs.setLong(i++, exeImovel);
                    cs.setString(i++, camadaImovel);
                    cs.setLong(i++, exeInsumo);
                    cs.setString(i++, camadaInsumo);
                    if (filtroTema != null) {
                        cs.setString(i++, filtroTema);
                    }
                    if (chamada.contains("calcular_ifc")) {
                        cs.setDate(i++, de == null ? null : Date.valueOf(de));
                        cs.setDate(i++, ate == null ? null : Date.valueOf(ate));
                    }
                    cs.setString(i++, competencia);
                    cs.setLong(i, usuarioId);
                    cs.execute();
                    return cs.getLong(1);
                }
            });
        } catch (DataAccessException falha) {
            throw traduzir(falha);
        }
    }

    // O IAPP: tres execucoes, duas camadas filtradas e dois filtros.
    private Long chamarIapp(Long exeImovel, String camadaImovel,
                            Long exeApp, String camadaApp, String filtroApp,
                            Long exeVeg, String camadaVeg, String filtroVeg,
                            String competencia, Long usuarioId) {
        try {
            return jdbc.execute((java.sql.Connection conexao) -> {
                try (CallableStatement cs = conexao.prepareCall(
                        "{ ? = call PKG_INDICADORES.calcular_iapp(?,?,?,?,?,?,?,?,?,?) }")) {
                    cs.registerOutParameter(1, Types.NUMERIC);
                    cs.setLong(2, exeImovel);
                    cs.setString(3, camadaImovel);
                    cs.setLong(4, exeApp);
                    cs.setString(5, camadaApp);
                    cs.setString(6, vazio(filtroApp) ? "APP TOTAL" : filtroApp);
                    cs.setLong(7, exeVeg);
                    cs.setString(8, camadaVeg);
                    cs.setString(9, vazio(filtroVeg) ? "REMANESCENTE" : filtroVeg);
                    cs.setString(10, competencia);
                    cs.setLong(11, usuarioId);
                    cs.execute();
                    return cs.getLong(1);
                }
            });
        } catch (DataAccessException falha) {
            throw traduzir(falha);
        }
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    // As excecoes -20061 a -20063 do PKG_INDICADORES sao regra de negocio
    // com a frase ja escrita, nao defeito: viram 409, nao 500.
    private static RuntimeException traduzir(DataAccessException falha) {
        if (falha.getMostSpecificCause() instanceof SQLException sql
                && sql.getErrorCode() >= 20051 && sql.getErrorCode() <= 20068) {
            return new RegraDeNegocioException(frase(sql.getMessage()));
        }
        return falha;
    }

    private static String frase(String bruto) {
        if (bruto == null) {
            return "O banco recusou a operacao.";
        }
        String primeira = bruto.split("\\R", 2)[0].trim();
        int doisPontos = primeira.indexOf(": ");
        return doisPontos >= 0 ? primeira.substring(doisPontos + 2).trim() : primeira;
    }

    private static String mensagemDe(RuntimeException falha) {
        String texto = falha.getMessage() == null ? falha.toString() : falha.getMessage();
        int corte = texto.indexOf("ORA-2");
        if (corte >= 0) {
            int fim = texto.indexOf("\n", corte);
            return fim > corte ? texto.substring(corte, fim).trim() : texto.substring(corte).trim();
        }
        return texto.length() > 500 ? texto.substring(0, 500) : texto;
    }
}