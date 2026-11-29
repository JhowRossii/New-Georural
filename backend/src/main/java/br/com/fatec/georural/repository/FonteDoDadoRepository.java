package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.FonteDoDado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface FonteDoDadoRepository extends JpaRepository<FonteDoDado, Long> {

    // join fetch porque a listagem mostra quem cadastrou. Sem ele seria
    // uma consulta por fonte, e com open-in-view desligado nem isso:
    // seria LazyInitializationException na serializacao.
    @Query("""
            select f from FonteDoDado f
              join fetch f.cadastradaPor
             order by f.nome
            """)
    List<FonteDoDado> listarComResponsavel();

    @Query("""
            select f from FonteDoDado f
              join fetch f.cadastradaPor
             where f.id = :id
            """)
    Optional<FonteDoDado> buscarComResponsavel(Long id);

    // Antecipa uk_fonte_nome com uma mensagem que explica o problema,
    // em vez de deixar o banco devolver ORA-00001.
    boolean existsByNomeIgnoreCase(String nome);

    boolean existsByNomeIgnoreCaseAndIdNot(String nome, Long id);
}
