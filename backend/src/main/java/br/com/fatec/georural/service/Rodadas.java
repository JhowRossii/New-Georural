package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.EtapaResponse;
import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.EtapaExecucao;
import br.com.fatec.georural.entity.ExecucaoPipeline;
import br.com.fatec.georural.entity.SituacaoConjunto;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.EtapaExecucaoRepository;
import br.com.fatec.georural.repository.ExecucaoPipelineRepository;
import br.com.fatec.georural.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// O contrato de etapa da decisao D5. Toda etapa entra por aqui.
//
// A regra que importa: nenhum metodo deste servico guarda estado em
// campo de objeto. Tudo que uma etapa precisa saber sai de uma consulta
// pelo identificador da rodada. E o que permite matar a aplicacao no
// meio de uma carga e continuar de onde parou.
@Service
public class Rodadas {

    private static final Logger log = LoggerFactory.getLogger(Rodadas.class);

    private final ExecucaoPipelineRepository execucoes;
    private final EtapaExecucaoRepository etapas;
    private final ArquivoBrutoRepository arquivos;
    private final UsuarioRepository usuarios;
    private final OrdemDasEtapas ordem;
    private final br.com.fatec.georural.config.RelogioDoBanco relogio;
    private final ObjectMapper json;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager em;

    public Rodadas(ExecucaoPipelineRepository execucoes, EtapaExecucaoRepository etapas,
                   ArquivoBrutoRepository arquivos, UsuarioRepository usuarios,
                   OrdemDasEtapas ordem, br.com.fatec.georural.config.RelogioDoBanco relogio,
                   ObjectMapper json) {
        this.execucoes = execucoes;
        this.etapas = etapas;
        this.arquivos = arquivos;
        this.usuarios = usuarios;
        this.ordem = ordem;
        this.relogio = relogio;
        this.json = json;
    }

    // Abre a rodada do arquivo, ou encontra a que ja existe. Chamar duas
    // vezes para o mesmo arquivo nao cria duas rodadas -- e o que torna
    // o disparo do Airflow seguro de repetir.
    @Transactional
    public ExecucaoPipeline abrirOuEncontrar(Long arquivoId, Long usuarioId) {
        ArquivoBruto arquivo = arquivos.findById(arquivoId)
                .orElseThrow(() -> new RegistroNaoEncontradoException("O arquivo", arquivoId));

        var conjunto = arquivo.getConjunto();
        if (conjunto.getSituacao() != SituacaoConjunto.ATIVO) {
            throw new RegraDeNegocioException("O conjunto \"" + conjunto.getNome()
                    + "\" esta arquivado e nao processa dado novo. Reative-o antes.");
        }

        String identificador = ExecucaoPipeline.identificador(conjunto.getId(), arquivoId);

        var existente = execucoes.bloquearPorRodada(identificador);
        if (existente.isPresent()) {
            ExecucaoPipeline rodada = existente.get();
            if (!rodada.aberta()) {
                exigirConjuntoLivre(conjunto.getId(), identificador);
                rodada.reabrir();
                log.info("Rodada {} reaberta.", identificador);
            }
            return rodada;
        }

        exigirConjuntoLivre(conjunto.getId(), identificador);

        try {
            ExecucaoPipeline nova = execucoes.saveAndFlush(new ExecucaoPipeline(
                    conjunto, arquivo, usuarios.getReferenceById(usuarioId)));
            log.info("Rodada {} aberta para o arquivo {}.", identificador, arquivoId);
            return nova;
        } catch (DataIntegrityViolationException colisao) {
            // Duas chamadas ao mesmo tempo: a conferencia acima passou nas
            // duas e o indice unico barrou a segunda. Quem garante e o
            // banco, e aqui so se traduz para linguagem de gente.
            log.warn("Colisao ao abrir a rodada {}: {}", identificador, colisao.getMostSpecificCause().getMessage());
            throw new RegraDeNegocioException(
                    "Outro processamento deste conjunto comecou neste instante. Tente de novo em seguida.");
        }
    }

    // Inicia uma tentativa da etapa. Tentativa nova nao apaga a anterior.
    //
    // US#10: a ordem e exigida AQUI, no unico ponto por onde toda etapa
    // passa. Poe-la no controller ou na DAG deixaria caminho por fora --
    // e foi por um caminho por fora que a rodada c24-a25 foi tratada sem
    // nunca ter sido validada.
    @Transactional
    public EtapaExecucao iniciar(String rodada, Etapa etapa) {
        ExecucaoPipeline execucao = bloquear(rodada);
        if (!execucao.aberta()) throw new RegraDeNegocioException("Rodada encerrada: " + rodada);
        exigirSemEtapaAtiva(execucao);

        var ultima = etapas.findFirstByExecucao_IdAndNomeOrderByTentativaDesc(execucao.getId(), etapa);

        if (ultima.isPresent() && !ultima.get().getSituacao().encerrada()) {
            throw new RegraDeNegocioException("A etapa " + etapa
                    + " desta rodada ja esta em andamento (tentativa "
                    + ultima.get().getTentativa() + "). Aguarde ou reexecute depois que ela encerrar.");
        }

        ordem.exigirPredecessora(execucao.getId(), rodada, etapa);

        int tentativa = ultima.map(anterior -> anterior.getTentativa() + 1).orElse(1);
        return etapas.saveAndFlush(new EtapaExecucao(execucao, etapa, tentativa));
    }

    @Transactional
    public EtapaExecucao iniciarPublicacao(String rodada, Long versaoId) {
        var execucao = bloquear(rodada);
        ordem.exigirVersaoPublicavel(execucao.getId(), rodada, versaoId);
        return iniciar(rodada, Etapa.PUBLICACAO);
    }

    @Transactional(readOnly = true)
    public void exigirVersaoPublicavel(String rodada, Long versaoId) {
        var execucao = exigirAberta(rodada);
        ordem.exigirVersaoPublicavel(execucao.getId(), rodada, versaoId);
    }

    // Encerra a tentativa, gravando no banco TUDO que a etapa seguinte
    // precisa. Depois disto a etapa seguinte pode rodar em outro
    // processo sabendo so o identificador da rodada.
    @Transactional
    public EtapaExecucao concluir(Long etapaId, SituacaoEtapa situacao,
                                  String mensagem, Map<String, Object> resultado) {
        EtapaExecucao etapa = etapas.findById(etapaId)
                .orElseThrow(() -> new RegistroNaoEncontradoException("A etapa", etapaId));

        bloquear(etapa.getExecucao().getRodada());
        em.refresh(etapa);
        if (etapa.getSituacao().encerrada()) {
            throw new RegraDeNegocioException("Esta tentativa da etapa " + etapa.getNome()
                    + " ja foi encerrada como " + etapa.getSituacao() + ".");
        }

        etapa.encerrar(situacao, mensagem, comoTexto(resultado), relogio.agora());
        return etapa;
    }

    // Encerrar a rodada libera o conjunto para a rodada seguinte, pela
    // via do indice unico sobre a expressao.
    @Transactional
    public ExecucaoPipeline encerrar(String rodada) {
        ExecucaoPipeline execucao = bloquear(rodada);
        exigirSemEtapaAtiva(execucao);

        if (execucao.aberta()) {
            Etapa terminal = Etapa.PUBLICACAO;
            boolean falha = false;
            for (Etapa nome : Etapa.values()) {
                if (nome.ordinal() > terminal.ordinal()) break;
                var ultima = etapas.findFirstByExecucao_IdAndNomeOrderByTentativaDesc(execucao.getId(), nome);
                if (ultima.isPresent() && (ultima.get().getSituacao() == SituacaoEtapa.FALHOU
                        || (nome == Etapa.VALIDACAO && !OrdemDasEtapas.validacaoApta(ultima.get()))
                        )) {
                    falha = true; break;
                }
                if (!ordem.concluidaValida(execucao.getId(), rodada, nome)) break;
            }
            if (!falha && !ordem.concluidaValida(execucao.getId(), rodada, terminal)) {
                throw new RegraDeNegocioException("Rodada com etapas obrigatorias pendentes: " + rodada);
            }
            execucao.encerrar(relogio.agora());
            log.info("Rodada {} encerrada.", rodada);
        }
        return execucao;
    }

    @Transactional(readOnly = true)
    public ExecucaoPipeline exigir(String rodada) {
        return execucoes.findByRodada(rodada)
                .orElseThrow(() -> new RegistroNaoEncontradoException("A rodada", rodada));
    }

    // O que uma etapa precisa para rodar, resolvido DENTRO da transacao
    // e entregue como ids e valores. O tipo do conjunto nao esta no
    // EntityGraph da rodada, e ler tip_esquema por fora dela daria
    // LazyInitializationException -- o mesmo tropeco que derrubou o lote
    // da US#02.
    public record DadosDaEtapa(Long execucaoId, Long arquivoId, String nomeOriginal,
                               String chaveObjeto, String competencia,
                               Long conjuntoId, String tipoCodigo, String tipoEsquema) {
    }

    @Transactional(readOnly = true)
    public DadosDaEtapa dadosDaEtapa(String rodada) {
        ExecucaoPipeline execucao = exigir(rodada);
        var arquivo = execucao.getArquivo();
        var tipo = execucao.getConjunto().getTipo();

        return new DadosDaEtapa(execucao.getId(), arquivo.getId(), arquivo.getNomeOriginal(),
                arquivo.getChaveObjeto(), arquivo.getCompetencia(),
                execucao.getConjunto().getId(), tipo.getCodigo(), tipo.getEsquema());
    }

    @Transactional(readOnly = true)
    public RodadaResponse estado(String rodada) {
        return montar(exigir(rodada));
    }

    // Exige transacao ativa: le conjunto, arquivo e responsavel, que sao
    // LAZY. Quem chama de fora de uma transacao usa estado(rodada).
    public RodadaResponse montar(ExecucaoPipeline execucao) {
        List<EtapaResponse> tentativas =
                etapas.findByExecucao_IdOrderByIniciadaEmAscIdAsc(execucao.getId()).stream()
                        .map(this::comoResposta)
                        .toList();

        var arquivo = execucao.getArquivo();
        return new RodadaResponse(
                execucao.getRodada(),
                execucao.aberta(),
                execucao.getConjunto().getId(),
                execucao.getConjunto().getNome(),
                arquivo.getId(),
                arquivo.getNomeOriginal(),
                arquivo.getCompetencia(),
                execucao.getAbertaPor().getNome(),
                execucao.getAbertaEm(),
                execucao.getEncerradaEm(),
                tentativas, requerIndicador(execucao));
    }

    private boolean requerIndicador(ExecucaoPipeline execucao) {
        return true;
    }

    private EtapaResponse comoResposta(EtapaExecucao etapa) {
        return new EtapaResponse(
                etapa.getNome().name(),
                etapa.getTentativa(),
                etapa.getSituacao().name(),
                etapa.getMensagem(),
                etapa.getIniciadaEm(),
                etapa.getEncerradaEm(),
                comoMapa(etapa.getResultado()));
    }

    private void exigirConjuntoLivre(Long conjuntoId, String identificador) {
        execucoes.findByConjunto_IdAndEncerradaEmIsNull(conjuntoId).ifPresent(aberta -> {
            if (!aberta.getRodada().equals(identificador)) {
                throw new RegraDeNegocioException("O conjunto \"" + aberta.getConjunto().getNome()
                        + "\" ja tem a rodada " + aberta.getRodada()
                        + " aberta, do arquivo \"" + aberta.getArquivo().getNomeOriginal()
                        + "\". Encerre-a antes de comecar outra.");
            }
        });
    }

    private ExecucaoPipeline bloquear(String rodada) {
        var execucao = execucoes.bloquearPorRodada(rodada)
                .orElseThrow(() -> new RegistroNaoEncontradoException("A rodada", rodada));
        em.refresh(execucao, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return execucao;
    }

    private void exigirSemEtapaAtiva(ExecucaoPipeline execucao) {
        if (etapas.existsByExecucao_IdAndSituacao(execucao.getId(), SituacaoEtapa.EM_ANDAMENTO)) {
            throw new RegraDeNegocioException("Existe uma etapa em andamento na rodada " + execucao.getRodada());
        }
    }

    private ExecucaoPipeline exigirAberta(String rodada) {
        ExecucaoPipeline execucao = exigir(rodada);
        if (!execucao.aberta()) {
            throw new RegraDeNegocioException("A rodada " + rodada
                    + " esta encerrada. Peca o processamento do arquivo de novo para reabri-la.");
        }
        return execucao;
    }

    private String comoTexto(Map<String, Object> resultado) {
        if (resultado == null || resultado.isEmpty()) {
            return null;
        }
        return json.writeValueAsString(resultado);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> comoMapa(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return json.readValue(texto, LinkedHashMap.class);
        } catch (RuntimeException falha) {
            // Nao deixa a consulta da rodada quebrar por causa de um
            // resultado malformado: o CHECK IS JSON do banco deveria ter
            // impedido isso, e se chegou aqui o lugar de reclamar e o log.
            log.error("Resultado de etapa gravado em formato invalido: {}", falha.toString());
            return null;
        }
    }
}