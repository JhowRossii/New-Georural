package br.com.fatec.georural.service;

import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.ItemDoPacote;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.ItemDoPacoteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// A parte transacional do inventario, separada pela mesma razao do
// RegistroDoAcervo: baixar e varrer um pacote estadual leva minutos, e
// segurar uma conexao do Oracle durante isso esgota o pool.
@Service
public class RegistroDoInventario {

    private static final Logger log = LoggerFactory.getLogger(RegistroDoInventario.class);

    private final ItemDoPacoteRepository itens;
    private final ArquivoBrutoRepository arquivos;

    public RegistroDoInventario(ItemDoPacoteRepository itens, ArquivoBrutoRepository arquivos) {
        this.itens = itens;
        this.arquivos = arquivos;
    }

    @Transactional
    public int substituir(Long arquivoId, List<LeitorDePacote.Item> lidos) {
        ArquivoBruto arquivo = arquivos.getReferenceById(arquivoId);

        int apagados = itens.apagarDoArquivo(arquivoId);
        if (apagados > 0) {
            log.info("Inventario do arquivo {} refeito: {} itens antigos descartados.", arquivoId, apagados);
        }

        // Troca a lista inteira em vez de casar item por item. O
        // inventario e derivado do conteudo, e o conteudo e imutavel --
        // entao a lista nova nunca contradiz a antiga, so a substitui.
        itens.saveAll(lidos.stream()
                .map(item -> new ItemDoPacote(arquivo, item.caminho(), item.nivel(),
                        item.formato(), item.tamanhoBytes()))
                .toList());

        return lidos.size();
    }
}
