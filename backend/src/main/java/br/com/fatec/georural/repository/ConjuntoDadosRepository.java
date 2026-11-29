package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.ConjuntoDados;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ConjuntoDadosRepository extends JpaRepository<ConjuntoDados, Long> {

    @Query("""
            select c from ConjuntoDados c
              join fetch c.fonte
              join fetch c.tipo
              join fetch c.cadastradoPor
             order by c.nome
            """)
    List<ConjuntoDados> listarCompleto();

    @Query("""
            select c from ConjuntoDados c
              join fetch c.fonte
              join fetch c.tipo
              join fetch c.cadastradoPor
             where c.id = :id
            """)
    Optional<ConjuntoDados> buscarCompleto(Long id);

    // Antecipa uk_conjunto_fonte_tipo.
    boolean existsByFonteIdAndTipoId(Long fonteId, Long tipoId);

    long countByFonteId(Long fonteId);
}
