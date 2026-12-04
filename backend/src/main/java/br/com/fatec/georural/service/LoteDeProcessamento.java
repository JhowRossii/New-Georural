package br.com.fatec.georural.service;

import br.com.fatec.georural.config.RelogioDoBanco;
import br.com.fatec.georural.dto.response.ItemDoLote;
import br.com.fatec.georural.dto.response.LoteResponse;
import br.com.fatec.georural.dto.response.RodadaResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// US#34.04 -- processar varios arquivos numa chamada so.
//
// SEQUENCIAL de proposito, e nao por preguica: um conjunto so admite uma
// rodada aberta por vez. Em paralelo, o segundo arquivo levaria 409 do
// proprio sistema. A trava e que dita o ritmo.
//
// Nao e @Transactional: cada arquivo abre e fecha a sua transacao por
// dentro, e prender uma conexao do Oracle durante um lote de 200
// arquivos derrubaria o pool inteiro.
@Service
public class LoteDeProcessamento {

    private static final Logger log = LoggerFactory.getLogger(LoteDeProcessamento.class);

    private final Inventario inventario;
    private final Ingestao ingestao;
    private final Pipeline pipeline;
    private final Rodadas rodadas;
    private final RelogioDoBanco relogio;

    public LoteDeProcessamento(Inventario inventario, Ingestao ingestao, Pipeline pipeline,
                               Rodadas rodadas, RelogioDoBanco relogio) {
        this.inventario = inventario;
        this.ingestao = ingestao;
        this.pipeline = pipeline;
        this.rodadas = rodadas;
        this.relogio = relogio;
    }

    public LoteResponse processar(List<Long> arquivoIds, Long usuarioId, boolean encerrarAoFim) {
        Instant comecou = relogio.agora();
        List<ItemDoLote> itens = new ArrayList<>();

        for (Long id : arquivoIds) {
            itens.add(umArquivo(id, usuarioId, encerrarAoFim));
        }

        Instant terminou = relogio.agora();

        int concluidos = (int) itens.stream().filter(ItemDoLote::completou).count();
        int falhados = (int) itens.stream().filter(x -> "FALHOU".equals(x.situacao())).count();

        return new LoteResponse(arquivoIds.size(), concluidos,
                itens.size() - concluidos - falhados, falhados,
                terminou.getEpochSecond() - comecou.getEpochSecond(), itens);
    }

    // Um arquivo ruim nao derruba o lote -- mesma regra do desfecho por
    // arquivo da US#34.01, so que agora no processamento.
    public ItemDoLote umArquivo(Long arquivoId, Long usuarioId, boolean encerrarAoFim) {
        String rodada = null;
        try {
            // Fora da transacao da rodada: varrer um pacote estadual leva
            // minutos e nenhuma conexao pode ficar presa nisso.
            var resumo = inventario.garantir(arquivoId);

            RodadaResponse abertura = ingestao.garantir(arquivoId, usuarioId, resumo);
            rodada = abertura.rodada();

            Pipeline.Resultado r = pipeline.executar(rodada, usuarioId);

            boolean encerrada = false;
            String aviso = "";
            boolean falhaTerminal = r.estado().etapas().stream()
                    .filter(e -> e.nome().equals(r.parouEm()))
                    .max(java.util.Comparator.comparingInt(e -> e.tentativa()))
                    .map(e -> "FALHOU".equals(e.situacao())).orElse(false);
            if (encerrarAoFim && (r.completou() || falhaTerminal)) {
                try {
                    rodadas.encerrar(rodada);
                    encerrada = true;
                } catch (RuntimeException naoEncerrou) {
                    // Nao engolido: sem encerrar, o proximo arquivo DO MESMO
                    // conjunto vai levar 409, e quem le o lote precisa saber
                    // por que o resto parou.
                    aviso = " Nao deu para encerrar a rodada: " + naoEncerrou.getMessage();
                }
            }

            String mensagem = (r.completou()
                    ? "Todas as etapas obrigatorias foram concluidas."
                    : "Parou em " + r.parouEm() + ": " + (r.passos().isEmpty() ? "" : r.passos().getLast().mensagem())) + aviso;

            return new ItemDoLote(arquivoId, rodada, r.completou(), r.parouEm(),
                    encerrada, r.completou() ? "CONCLUIDO" : falhaTerminal ? "FALHOU" : "PARCIAL", mensagem, rodadas.estado(rodada));

        } catch (RuntimeException falha) {
            log.warn("Lote: arquivo {} falhou ({}): {}", arquivoId, rodada, falha.toString());
            return new ItemDoLote(arquivoId, rodada, false, null, false,
                    "FALHOU", falha.getMessage(), null);
        }
    }
}