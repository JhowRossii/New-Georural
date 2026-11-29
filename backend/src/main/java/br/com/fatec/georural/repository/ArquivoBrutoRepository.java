package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.ArquivoBruto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ArquivoBrutoRepository extends JpaRepository<ArquivoBruto, Long> {

    // A identidade do arquivo, igual a uk_arq_con_comp_hash. Antecipa a
    // restricao do banco para que duplicado vire um desfecho explicado,
    // e nao um ORA-00001 no meio de um lote.
    Optional<ArquivoBruto> findByConjunto_IdAndCompetenciaAndHash(
            Long conjuntoId, String competencia, String hash);

    // EntityGraph nas duas listagens porque a lista mostra o nome de quem
    // enviou: sem isso sao N consultas extras para uma pagina de N linhas.
    // Seguro de paginar por serem associacoes ManyToOne, nao colecoes.
    @EntityGraph(attributePaths = {"conjunto", "enviadoPor"})
    Page<ArquivoBruto> findByConjunto_Id(Long conjuntoId, Pageable pagina);

    @EntityGraph(attributePaths = {"conjunto", "enviadoPor"})
    Page<ArquivoBruto> findByConjunto_IdAndCompetencia(
            Long conjuntoId, String competencia, Pageable pagina);

    // Duas consultas em vez de uma com "(:competencia is null or ...)":
    // parametro nulo comparado com IS NULL depende de o driver saber o
    // tipo, e no Oracle isso ja rendeu ORA-00932. A escolha fica no
    // servico, onde da para ler.

    @Override
    @EntityGraph(attributePaths = {"conjunto", "enviadoPor"})
    Optional<ArquivoBruto> findById(Long id);
}
