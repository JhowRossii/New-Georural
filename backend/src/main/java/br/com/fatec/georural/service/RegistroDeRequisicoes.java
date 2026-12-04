package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.DesempenhoResponse;
import br.com.fatec.georural.dto.response.ErrosResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

// US#30. Desempenho e erros recentes vivem em memoria, de proposito:
// nenhuma tabela nova, nenhuma migracao, nenhuma escrita no caminho
// quente da requisicao. O preco e zerar no restart -- que e aceitavel
// para uma tela que se chama "erros RECENTES".
@Component
public class RegistroDeRequisicoes {

    private static final int TETO_DE_ERROS = 500;

    private final Map<String, Acumulado> porRota = new ConcurrentHashMap<>();
    private final Deque<ErrosResponse.Erro> erros = new ArrayDeque<>();
    private final AtomicLong sequencia = new AtomicLong();

    private final int limiteSegundos;

    public RegistroDeRequisicoes(
            @Value("${georural.monitoramento.limite-segundos:3}") int limiteSegundos) {
        this.limiteSegundos = limiteSegundos;
    }

    private static final class Acumulado {
        final AtomicLong chamadas = new AtomicLong();
        final AtomicLong erros = new AtomicLong();
        final AtomicLong somaMs = new AtomicLong();
        final AtomicLong maximoMs = new AtomicLong();
    }

    public void registrar(String metodo, String rota, long millis, int status) {
        Acumulado a = porRota.computeIfAbsent(metodo + " " + rota, chave -> new Acumulado());

        a.chamadas.incrementAndGet();
        a.somaMs.addAndGet(millis);
        a.maximoMs.accumulateAndGet(millis, Math::max);

        if (status >= 400) {
            a.erros.incrementAndGet();
        }
    }

    // Chamado pelo TratadorDeErros: e o funil unico por onde todo erro
    // do MVC passa, entao nao existe erro que escape deste registro.
    public void registrarErro(String metodo, String rota, int status,
                              String mensagem, String excecao) {
        ErrosResponse.Erro erro = new ErrosResponse.Erro(
                sequencia.incrementAndGet(), Instant.now(), mensagem, excecao,
                metodo, rota, status);

        synchronized (erros) {
            erros.addFirst(erro);
            while (erros.size() > TETO_DE_ERROS) {
                erros.removeLast();
            }
        }
    }

    public DesempenhoResponse desempenho() {
        List<DesempenhoResponse.Rota> rotas = new ArrayList<>();

        porRota.forEach((chave, a) -> {
            int espaco = chave.indexOf(' ');
            long chamadas = a.chamadas.get();

            rotas.add(new DesempenhoResponse.Rota(
                    chave.substring(0, espaco),
                    chave.substring(espaco + 1),
                    chamadas,
                    a.erros.get(),
                    chamadas == 0 ? 0 : a.somaMs.get() / chamadas,
                    a.maximoMs.get()));
        });

        rotas.sort(Comparator.comparingLong(DesempenhoResponse.Rota::maximoMs).reversed());

        return new DesempenhoResponse(limiteSegundos, rotas);
    }

    public ErrosResponse erros(Instant de, Instant ate, int limite, int deslocamento) {
        List<ErrosResponse.Erro> copia;

        synchronized (erros) {
            copia = new ArrayList<>(erros);
        }

        List<ErrosResponse.Erro> filtrados = copia.stream()
                .filter(e -> de == null || !e.dataHora().isBefore(de))
                .filter(e -> ate == null || !e.dataHora().isAfter(ate))
                .toList();

        int inicio = Math.min(Math.max(deslocamento, 0), filtrados.size());
        int fim = Math.min(inicio + Math.max(limite, 1), filtrados.size());

        return new ErrosResponse(filtrados.size(), limite, filtrados.subList(inicio, fim));
    }
}