package br.com.fatec.georural.repository;

import br.com.fatec.georural.entity.TipoConjunto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TipoConjuntoRepository extends JpaRepository<TipoConjunto, Long> {

    List<TipoConjunto> findAllByOrderByNomeAsc();
}
