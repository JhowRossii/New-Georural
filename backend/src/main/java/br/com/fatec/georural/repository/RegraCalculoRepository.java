package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.RegraCalculo;
import br.com.fatec.georural.entity.SituacaoRegra;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RegraCalculoRepository extends JpaRepository<RegraCalculo, Long> {

    Optional<RegraCalculo> findByIndicadorAndSituacao(String indicador, SituacaoRegra situacao);

    List<RegraCalculo> findByIndicadorOrderByVersaoDesc(String indicador);

    List<RegraCalculo> findAllByOrderByIndicadorAscVersaoDesc();

    Optional<RegraCalculo> findTopByIndicadorOrderByVersaoDesc(String indicador);
}