package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.ExecucaoPipeline;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.repository.EtapaExecucaoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

// A etapa INGESTAO. Primeira etapa a usar o contrato da M2.2, e a mais
// simples de todas: o arquivo JA esta na zona bruta quando ela roda --
// quem o colocou la foi o envio da US#02.
//
// Entao ela nao move byte nenhum. O que ela faz e registrar, no estado
// da rodada, qual objeto as etapas seguintes devem ler. Sem esse
// registro, a VALIDACAO precisaria receber o arquivo por parametro, e
// seria exatamente o estado em memoria que a D5 proibe.
@Service
public class Ingestao {

    private final Rodadas rodadas;
    private final EtapaExecucaoRepository etapas;

    public Ingestao(Rodadas rodadas, EtapaExecucaoRepository etapas) {
        this.rodadas = rodadas;
        this.etapas = etapas;
    }

    // Transacao unica: abrir a rodada e registrar a ingestao e um ato so.
    // Rodada aberta sem etapa nenhuma seria um conjunto travado sem nada
    // acontecendo nele.
    @Transactional
    public RodadaResponse garantir(Long arquivoId, Long usuarioId, Inventario.Resumo inventario) {
        ExecucaoPipeline execucao = rodadas.abrirOuEncontrar(arquivoId, usuarioId);

        var ultima = etapas.findFirstByExecucao_IdAndNomeOrderByTentativaDesc(
                execucao.getId(), Etapa.INGESTAO);

        // Idempotente: se a ingestao desta rodada ja concluiu, pedir
        // processamento de novo nao cria tentativa a mais. Repetir o
        // disparo precisa ser inofensivo.
        boolean precisa = ultima.isEmpty() || !ultima.get().getSituacao().deixaSeguir();
        if (precisa) {
            executar(execucao, inventario);
        }

        return rodadas.montar(execucao);
    }

    // Reexecucao e explicita: sempre cria tentativa nova, mesmo que a
    // anterior tenha concluido. E o endpoint que a D5 exige -- "pode ser
    // reexecutada sozinha".
    @Transactional
    public RodadaResponse reexecutar(String rodada, Long usuarioId, Inventario.Resumo inventario) {
        ExecucaoPipeline execucao = rodadas.exigir(rodada);
        executar(execucao, inventario);
        return rodadas.montar(execucao);
    }

    private void executar(ExecucaoPipeline execucao, Inventario.Resumo inventario) {
        var etapa = rodadas.iniciar(execucao.getRodada(), Etapa.INGESTAO);

        // COM_RESSALVA quando o inventario saiu incompleto: deu resultado
        // util, mas parcial. Marcar como CONCLUIDA esconderia que falta
        // conteudo, e como FALHOU pararia o pipeline sem motivo.
        boolean completo = inventario == null || inventario.completo();
        var situacao = completo ? SituacaoEtapa.CONCLUIDA : SituacaoEtapa.COM_RESSALVA;

        String mensagem = completo
                ? "O arquivo ja estava guardado na zona bruta; a ingestao registrou qual objeto processar."
                : "O arquivo esta guardado, mas a lista do conteudo saiu incompleta. " + inventario.ressalva();

        rodadas.concluir(etapa.getId(), situacao, mensagem,
                retrato(execucao.getArquivo(), inventario));
    }

    // O que a etapa seguinte precisa, e nada alem disso. Quem le a
    // VALIDACAO encontra aqui a chave do objeto e o hash -- e com o hash
    // da para provar que leu o mesmo arquivo que entrou.
    private static Map<String, Object> retrato(ArquivoBruto arquivo, Inventario.Resumo inventario) {
        var retrato = new LinkedHashMap<String, Object>();
        retrato.put("arquivoId", arquivo.getId());
        retrato.put("conjuntoId", arquivo.getConjunto().getId());
        retrato.put("competencia", arquivo.getCompetencia());
        retrato.put("zona", Zona.BRUTA.name());
        retrato.put("chaveObjeto", arquivo.getChaveObjeto());
        retrato.put("hash", arquivo.getHash());
        retrato.put("tamanhoBytes", arquivo.getTamanhoBytes());
        retrato.put("nomeOriginal", arquivo.getNomeOriginal());

        // O inventario entra no estado da rodada porque e justamente o
        // que a VALIDACAO precisa para saber o que abrir dentro do
        // pacote. Sem isto ela teria que inventariar de novo.
        if (inventario != null) {
            retrato.put("pacote", inventario.pacote());
            retrato.put("itensNoPacote", inventario.itens());
            retrato.put("inventarioCompleto", inventario.completo());
            retrato.put("formatosNoPacote", inventario.formatos());
            if (inventario.ressalva() != null) {
                retrato.put("ressalvaDoInventario", inventario.ressalva());
            }
        }

        return retrato;
    }
}
