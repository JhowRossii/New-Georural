package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.ItemDoPacote;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ItemDoPacoteRepository extends JpaRepository<ItemDoPacote, Long> {

    Page<ItemDoPacote> findByArquivo_Id(Long arquivoId, Pageable pagina);

    long countByArquivo_Id(Long arquivoId);

    // Reinventariar troca a lista inteira em vez de tentar casar item por
    // item. O inventario e derivado do conteudo: se o conteudo nao muda
    // -- e nao muda, o arquivo e imutavel -- a lista nova e igual, e se o
    // leitor melhorou, a nova vale mais que a antiga.
    @Modifying
    @Query("delete from ItemDoPacote i where i.arquivo.id = :arquivoId")
    int apagarDoArquivo(@Param("arquivoId") Long arquivoId);

    // Os formatos distintos encontrados, para a etapa seguinte saber com
    // o que esta lidando sem varrer a lista inteira.
    @Query("""
            select distinct i.formato from ItemDoPacote i
             where i.arquivo.id = :arquivoId and i.formato is not null
             order by i.formato
            """)
    List<String> formatosDoArquivo(@Param("arquivoId") Long arquivoId);
}
