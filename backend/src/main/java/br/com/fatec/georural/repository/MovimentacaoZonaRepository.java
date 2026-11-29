package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.MovimentacaoZona;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MovimentacaoZonaRepository extends JpaRepository<MovimentacaoZona, Long> {

    // Em ordem de tempo crescente porque a trajetoria e lida do inicio
    // para o fim, e a ultima linha e a zona onde o arquivo esta agora.
    @EntityGraph(attributePaths = {"responsavel"})
    List<MovimentacaoZona> findByArquivo_IdOrderByOcorridoEmAsc(Long arquivoId);
}
