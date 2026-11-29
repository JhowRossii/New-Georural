package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.ExecucaoPipeline;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ExecucaoPipelineRepository extends JpaRepository<ExecucaoPipeline, Long> {

    // A porta de entrada de toda etapa: dado o identificador da rodada,
    // achar tudo que ela precisa. E isto que permite a etapa seguinte
    // rodar em outro processo, depois de um reinicio, sabendo so o id.
    @EntityGraph(attributePaths = {"conjunto", "arquivo", "abertaPor"})
    Optional<ExecucaoPipeline> findByRodada(String rodada);

    @EntityGraph(attributePaths = {"conjunto", "arquivo", "abertaPor"})
    Optional<ExecucaoPipeline> findByConjunto_IdAndEncerradaEmIsNull(Long conjuntoId);
}
