package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.EtapaExecucao;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EtapaExecucaoRepository extends JpaRepository<EtapaExecucao, Long> {

    // O estado atual de uma etapa e a tentativa de maior numero. Nao
    // existe coluna dizendo "esta e a atual": derivar da ordem evita o
    // par de dados que discorda de si mesmo.
    Optional<EtapaExecucao> findFirstByExecucao_IdAndNomeOrderByTentativaDesc(
            Long execucaoId, Etapa nome);

    boolean existsByExecucao_IdAndSituacao(Long execucaoId, br.com.fatec.georural.entity.SituacaoEtapa situacao);

    List<EtapaExecucao> findByExecucao_IdOrderByIniciadaEmAscIdAsc(Long execucaoId);
}
