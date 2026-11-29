package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.Quarentena;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QuarentenaRepository extends JpaRepository<Quarentena, Long> {

    Page<Quarentena> findByArquivo_Id(Long arquivoId, Pageable pagina);

    Page<Quarentena> findByExecucao_Id(Long execucaoId, Pageable pagina);

    long countByExecucao_Id(Long execucaoId);

    // Revalidar troca as reprovacoes da rodada em vez de somar: duas
    // tentativas da mesma etapa produziriam o dobro das linhas, e a
    // tentativa antiga nao diz mais nada de util -- o historico de
    // TENTATIVAS fica na ETAPA_EXECUCAO, que e o lugar dele.
    @Modifying
    @Query("delete from Quarentena q where q.execucao.id = :execucaoId")
    int apagarDaExecucao(@Param("execucaoId") Long execucaoId);

    @Query("""
            select q.regra, count(q) from Quarentena q
             where q.execucao.id = :execucaoId
             group by q.regra
             order by count(q) desc
            """)
    List<Object[]> contarPorRegra(@Param("execucaoId") Long execucaoId);
}
