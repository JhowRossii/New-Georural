package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.AuditoriaResponse;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.entity.Auditoria;
import br.com.fatec.georural.repository.AuditoriaRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Locale;

@Service
public class ConsultaDeAuditoria {
    private final AuditoriaRepository repositorio;
    public ConsultaDeAuditoria(AuditoriaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Transactional(readOnly = true)
    public Pagina<AuditoriaResponse> listar(String acao, Long usuarioId,
            LocalDate de, LocalDate ate, int pagina, int tamanho) {
        if (pagina < 0 || tamanho < 1 || tamanho > 100 ||
                (long) pagina * tamanho > Integer.MAX_VALUE ||
                (usuarioId != null && usuarioId <= 0) ||
                (de != null && ate != null && de.isAfter(ate))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filtros de auditoria invalidos.");
        }
        Specification<Auditoria> filtro = (raiz, consulta, cb) -> {
            var condicoes = new ArrayList<Predicate>();
            if (acao != null && !acao.isBlank())
                condicoes.add(cb.equal(raiz.get("operacao"), acao.trim().toUpperCase(Locale.ROOT)));
            if (usuarioId != null)
                condicoes.add(cb.equal(raiz.get("usuarioId"), usuarioId));
            if (de != null)
                condicoes.add(cb.greaterThanOrEqualTo(raiz.<Instant>get("dataHora"), de.atStartOfDay().toInstant(ZoneOffset.UTC)));
            if (ate != null)
                condicoes.add(cb.lessThan(raiz.<Instant>get("dataHora"), ate.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)));
            return cb.and(condicoes.toArray(Predicate[]::new));
        };
        var ordem = Sort.by(Sort.Direction.DESC, "dataHora", "id");
        return Pagina.de(repositorio.findAll(filtro, PageRequest.of(pagina, tamanho, ordem)), AuditoriaResponse::de);
    }
}
