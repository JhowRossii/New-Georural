package br.com.fatec.georural.service;

import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.ItemDoPacoteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// US#02.4 -- descobrir o que vem dentro do pacote recebido.
//
// Nao e @Transactional de proposito: baixar o objeto e varrer o zip
// acontece FORA de qualquer transacao, e so a gravacao da lista entra
// numa, no RegistroDoInventario.
@Service
public class Inventario {

    private static final Logger log = LoggerFactory.getLogger(Inventario.class);

    // ZIP e o unico que o LeitorDePacote sabe abrir. Os outros dois sao
    // aceitos na entrada e reconhecidos aqui, mas o inventario deles sai
    // com ressalva em vez de sair vazio fingindo que nao tem nada
    // dentro.
    private static final String ZIP = "ZIP";
    private static final Set<String> CONTEINERES = Set.of(ZIP, "GZ", "7Z");

    private final ArquivoBrutoRepository arquivos;
    private final ItemDoPacoteRepository itens;
    private final ArmazenamentoDeObjetos armazenamento;
    private final LeitorDePacote leitor;
    private final RegistroDoInventario registro;

    public Inventario(ArquivoBrutoRepository arquivos, ItemDoPacoteRepository itens,
                      ArmazenamentoDeObjetos armazenamento, LeitorDePacote leitor,
                      RegistroDoInventario registro) {
        this.arquivos = arquivos;
        this.itens = itens;
        this.armazenamento = armazenamento;
        this.leitor = leitor;
        this.registro = registro;
    }

    public record Resumo(boolean pacote, long itens, boolean completo,
                         String ressalva, List<String> formatos) {

        static Resumo naoEhPacote() {
            return new Resumo(false, 0, true, null, List.of());
        }

        static Resumo semLeitor(String formato) {
            return new Resumo(true, 0, false,
                    "Pacote ." + formato.toLowerCase(Locale.ROOT)
                    + " ainda nao e aberto para inventario nesta versao. "
                    + "O arquivo esta guardado inteiro e intocado na zona bruta.",
                    List.of());
        }
    }

    // Idempotente e barato na segunda chamada: o arquivo e imutavel,
    // logo o inventario dele tambem. Se ja existe lista, nao baixa nada.
    public Resumo garantir(Long arquivoId) {
        ArquivoBruto arquivo = arquivos.findById(arquivoId)
                .orElseThrow(() -> new RegistroNaoEncontradoException("O arquivo", arquivoId));

        String formato = formato(arquivo.getNomeOriginal());
        if (formato == null || !CONTEINERES.contains(formato)) {
            return Resumo.naoEhPacote();
        }
        if (!ZIP.equals(formato)) {
            return Resumo.semLeitor(formato);
        }

        long jaTem = itens.countByArquivo_Id(arquivoId);
        if (jaTem > 0) {
            return new Resumo(true, jaTem, true, null, itens.formatosDoArquivo(arquivoId));
        }

        return executar(arquivo);
    }

    // Reler o pacote na mao, quando o leitor melhorou ou a lista anterior
    // saiu incompleta.
    public Resumo refazer(Long arquivoId) {
        ArquivoBruto arquivo = arquivos.findById(arquivoId)
                .orElseThrow(() -> new RegistroNaoEncontradoException("O arquivo", arquivoId));

        String formato = formato(arquivo.getNomeOriginal());
        if (formato == null || !CONTEINERES.contains(formato)) {
            return Resumo.naoEhPacote();
        }
        if (!ZIP.equals(formato)) {
            return Resumo.semLeitor(formato);
        }
        return executar(arquivo);
    }

    private Resumo executar(ArquivoBruto arquivo) {
        LeitorDePacote.Inventario lido;

        // O stream vem do Object Storage e precisa ser fechado aqui: o
        // conector da SDK avisa que stream nao fechado prende a conexao
        // do pool dele indefinidamente.
        try (InputStream conteudo = armazenamento.abrir(Zona.BRUTA, arquivo.getChaveObjeto())) {
            lido = leitor.inventariar(conteudo, arquivo.getNomeOriginal());
        } catch (Exception falha) {
            log.error("Falha ao inventariar o arquivo {} ({}): {}",
                    arquivo.getId(), arquivo.getChaveObjeto(), falha.toString(), falha);
            return new Resumo(true, 0, false,
                    "Nao foi possivel ler o conteudo do pacote: " + falha.getMessage(), List.of());
        }

        int gravados = registro.substituir(arquivo.getId(), lido.itens());
        log.info("Inventario do arquivo {}: {} itens, completo={}.",
                arquivo.getId(), gravados, lido.completo());

        return new Resumo(true, gravados, lido.completo(), lido.ressalva(),
                itens.formatosDoArquivo(arquivo.getId()));
    }

    private static String formato(String nome) {
        if (nome == null) {
            return null;
        }
        int ponto = nome.lastIndexOf('.');
        if (ponto < 0 || ponto == nome.length() - 1) {
            return null;
        }
        return nome.substring(ponto + 1).toUpperCase(Locale.ROOT);
    }
}
