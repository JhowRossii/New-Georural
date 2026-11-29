package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.esquema.EsquemaDoTipo;
import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.service.leitura.Amostra;
import br.com.fatec.georural.service.leitura.ColetorDeAmostras;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// A etapa VALIDACAO, no contrato da M2.2. US#08.
//
// Nao e @Transactional: baixar e varrer um shapefile de 83 MB leva
// minutos, e nenhuma conexao do Oracle pode ficar presa durante isso. A
// leitura e a conferencia acontecem fora de transacao, e so a gravacao
// entra numa, no RegistroDaQuarentena.
@Service
public class EtapaValidacao {

    private static final Logger log = LoggerFactory.getLogger(EtapaValidacao.class);

    private static final int TETO_DE_REGISTROS_POR_CAMADA = 200_000;

    private final Rodadas rodadas;
    private final LeitorDeEsquema leitorDeEsquema;
    private final ColetorDeAmostras coletor;
    private final Validacao validacao;
    private final ArmazenamentoDeObjetos armazenamento;
    private final RegistroDaQuarentena registro;

    public EtapaValidacao(Rodadas rodadas, LeitorDeEsquema leitorDeEsquema,
                          ColetorDeAmostras coletor, Validacao validacao,
                          ArmazenamentoDeObjetos armazenamento,
                          RegistroDaQuarentena registro) {
        this.rodadas = rodadas;
        this.leitorDeEsquema = leitorDeEsquema;
        this.coletor = coletor;
        this.validacao = validacao;
        this.armazenamento = armazenamento;
        this.registro = registro;
    }

    public RodadaResponse executar(String rodada, Long usuarioId) {
        Dados dados = carregar(rodada);
        var etapa = rodadas.iniciar(rodada, Etapa.VALIDACAO);

        // Tipo sem esquema nao e falha: hoje APP e BIOMA estao assim,
        // porque nao ha arquivo real delas em maos. A etapa encerra com
        // ressalva dizendo isso, em vez de aprovar no vazio.
        if (dados.esquema().isEmpty()) {
            rodadas.concluir(etapa.getId(), SituacaoEtapa.COM_RESSALVA,
                    "O tipo " + dados.tipoCodigo() + " ainda nao tem esquema declarado, "
                    + "entao nao houve o que conferir. Nada foi aprovado nem reprovado.",
                    Map.of("validado", false, "motivo", "tipo sem tip_esquema"));
            return rodadas.estado(rodada);
        }

        EsquemaDoTipo esquema = dados.esquema().get();
        List<Amostra> amostras;
        String ressalvaDaLeitura;

        try (InputStream conteudo = armazenamento.abrir(Zona.BRUTA, dados.chaveObjeto())) {
            var coleta = coletor.coletar(conteudo, dados.nomeOriginal(), TETO_DE_REGISTROS_POR_CAMADA);
            amostras = coleta.amostras();
            ressalvaDaLeitura = coleta.ressalva();
        } catch (Exception falha) {
            log.error("Falha ao ler o arquivo {} para validar: {}",
                    dados.arquivoId(), falha.toString(), falha);
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    "Nao foi possivel ler o arquivo guardado para validar: " + falha.getMessage(),
                    Map.of("validado", false));
            return rodadas.estado(rodada);
        }

        if (amostras.isEmpty()) {
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    "Nenhuma camada legivel foi encontrada no arquivo."
                    + (ressalvaDaLeitura == null ? "" : " " + ressalvaDaLeitura),
                    Map.of("validado", false));
            return rodadas.estado(rodada);
        }

        var resultado = validacao.conferir(amostras, esquema);
        int reprovados = registro.gravar(dados.execucaoId(), dados.arquivoId(), usuarioId,
                resultado.reprovacoes(), esquema);

        rodadas.concluir(etapa.getId(), situacao(resultado, reprovados),
                mensagem(resultado, reprovados, ressalvaDaLeitura),
                retrato(dados, amostras, resultado, reprovados, ressalvaDaLeitura));

        return rodadas.estado(rodada);
    }

    // CONCLUIDA so quando nada reprovou e nada ficou pela metade.
    // COM_RESSALVA quando separou registro ou a leitura foi parcial: nos
    // dois casos a etapa produziu resultado util e incompleto, e e para
    // isso que esse estado existe.
    private static SituacaoEtapa situacao(Validacao.Resultado resultado, int reprovados) {
        if (reprovados == 0 && resultado.completo()) {
            return SituacaoEtapa.CONCLUIDA;
        }
        return SituacaoEtapa.COM_RESSALVA;
    }

    private static String mensagem(Validacao.Resultado resultado, int reprovados, String ressalva) {
        if (reprovados == 0) {
            return "Validacao sem reprovacao: " + resultado.aprovados() + " registro(s) aprovado(s)."
                    + (ressalva == null ? "" : " " + ressalva);
        }
        return reprovados + " registro(s) separado(s) em quarentena, "
                + resultado.aprovados() + " aprovado(s)."
                + (resultado.ressalva() == null ? "" : " " + resultado.ressalva())
                + (ressalva == null ? "" : " " + ressalva);
    }

    private static Map<String, Object> retrato(Dados dados, List<Amostra> amostras,
                                               Validacao.Resultado resultado, int reprovados,
                                               String ressalvaDaLeitura) {
        var retrato = new LinkedHashMap<String, Object>();
        retrato.put("validado", true);
        retrato.put("arquivoId", dados.arquivoId());
        retrato.put("aprovados", resultado.aprovados());
        retrato.put("reprovados", reprovados);
        retrato.put("completo", resultado.completo());

        var camadas = new ArrayList<Map<String, Object>>();
        for (Amostra amostra : amostras) {
            var linha = new LinkedHashMap<String, Object>();
            linha.put("camada", amostra.camada());
            linha.put("formato", amostra.formato());
            linha.put("geometria", amostra.geometria());
            linha.put("srs", amostra.srs());
            linha.put("registros", amostra.totalDeRegistros());
            linha.put("campos", amostra.campos());
            camadas.add(linha);
        }
        retrato.put("camadas", camadas);

        // Contagem por regra: e o que a tela mostra primeiro, porque diz
        // qual defeito domina o arquivo.
        var porRegra = new LinkedHashMap<String, Long>();
        resultado.reprovacoes().forEach(r ->
                porRegra.merge(r.regra().name(), 1L, Long::sum));
        retrato.put("porRegra", porRegra);

        if (ressalvaDaLeitura != null) {
            retrato.put("ressalvaDaLeitura", ressalvaDaLeitura);
        }
        return retrato;
    }

    private Dados carregar(String rodada) {
        var dados = rodadas.dadosDaEtapa(rodada);
        return new Dados(dados.execucaoId(), dados.arquivoId(), dados.nomeOriginal(),
                dados.chaveObjeto(), dados.tipoCodigo(),
                leitorDeEsquema.ler(dados.tipoCodigo(), dados.tipoEsquema()));
    }

    // So ids e valores: nada de entidade do Hibernate atravessando a
    // leitura, que dura minutos e acontece fora de transacao.
    private record Dados(Long execucaoId, Long arquivoId, String nomeOriginal,
                         String chaveObjeto, String tipoCodigo,
                         Optional<EsquemaDoTipo> esquema) {
    }
}
