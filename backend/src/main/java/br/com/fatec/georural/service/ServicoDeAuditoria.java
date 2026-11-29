package br.com.fatec.georural.service;

import br.com.fatec.georural.config.ContextoDeAuditoria;
import br.com.fatec.georural.config.CorrelacaoFilter;
import br.com.fatec.georural.entity.Auditoria;
import br.com.fatec.georural.entity.Operacao;
import br.com.fatec.georural.entity.Origem;
import br.com.fatec.georural.repository.AuditoriaRepository;
import br.com.fatec.georural.security.UsuarioAutenticado;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class ServicoDeAuditoria {

    private static final Logger log = LoggerFactory.getLogger(ServicoDeAuditoria.class);

    private static final int LIMITE_ROTA = 200;

    private final AuditoriaRepository repositorio;
    private final ObjectMapper json;

    public ServicoDeAuditoria(AuditoriaRepository repositorio, ObjectMapper json) {
        this.repositorio = repositorio;
        this.json = json;
    }

    // REQUIRES_NEW de proposito. A transacao do controller ja terminou
    // quando chegamos aqui, e quando ela terminou em rollback e
    // justamente o caso que mais interessa ao auditor: a tentativa que
    // falhou. Se a auditoria dividisse transacao com o negocio, toda
    // tentativa barrada sumiria junto com ele.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrar(HttpServletRequest requisicao, int resultado,
                          String entidade, Operacao operacao,
                          ContextoDeAuditoria.Detalhe detalhe) {

        String correlacao = MDC.get(CorrelacaoFilter.CHAVE_MDC);
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();

        if (autenticacao == null
                || !(autenticacao.getPrincipal() instanceof UsuarioAutenticado usuario)) {
            // Sem ator identificado nao existe registro de auditoria:
            // usu_id e NOT NULL e inventar um responsavel seria pior do
            // que nao registrar. Fica no log, com o mesmo codigo.
            log.warn("Acao sem responsavel identificado em {} {} -> {}. Nao auditada.",
                    requisicao.getMethod(), requisicao.getRequestURI(), resultado);
            return;
        }

        try {
            repositorio.save(new Auditoria(
                    usuario.id(),
                    usuario.nome(),
                    operacao,
                    entidade,
                    detalhe == null ? null : detalhe.registroId(),
                    comoJson(detalhe == null ? null : detalhe.antes()),
                    comoJson(detalhe == null ? null : detalhe.depois()),
                    Origem.doCliente(clienteDoToken(autenticacao)),
                    requisicao.getRemoteAddr(),
                    rota(requisicao),
                    resultado,
                    correlacao));
        } catch (RuntimeException falha) {
            // A resposta ja foi enviada; nao da para desfazer a acao por
            // causa da trilha. O que da e gritar no log com o mesmo
            // codigo, para que a falta seja encontravel depois.
            log.error("Falha ao gravar auditoria de {} {} (usuario {}, correlacao {}).",
                    requisicao.getMethod(), requisicao.getRequestURI(),
                    usuario.id(), correlacao, falha);
        }
    }

    private static String clienteDoToken(Authentication autenticacao) {
        return autenticacao.getCredentials() instanceof Jwt token
                ? token.getClaimAsString("azp")
                : null;
    }

    // Sem query string: ela pode carregar token, e token em tabela de
    // auditoria e vazamento permanente.
    private static String rota(HttpServletRequest requisicao) {
        String rota = requisicao.getMethod() + " " + requisicao.getRequestURI();
        return rota.length() > LIMITE_ROTA ? rota.substring(0, LIMITE_ROTA) : rota;
    }

    private String comoJson(Object estado) {
        if (estado == null) {
            return null;
        }
        try {
            return json.writeValueAsString(estado);
        } catch (RuntimeException falha) {
            log.error("Nao foi possivel serializar o estado para a auditoria.", falha);
            return null;
        }
    }
}
