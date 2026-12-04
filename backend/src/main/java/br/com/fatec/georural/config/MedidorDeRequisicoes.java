package br.com.fatec.georural.config;

import br.com.fatec.georural.service.RegistroDeRequisicoes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;

// US#30. Filtro, nao interceptador: assim nao precisa entrar no
// WebMvcConfig e nao disputa ordem com o AuditoriaInterceptor.
//
// A rota registrada e o PADRAO (/api/v1/arquivos/{id}), nao a URI --
// senao cada id vira uma linha propria e a tela fica inutil.
@Component
public class MedidorDeRequisicoes extends OncePerRequestFilter {

    private final RegistroDeRequisicoes registro;

    public MedidorDeRequisicoes(RegistroDeRequisicoes registro) {
        this.registro = registro;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requisicao) {
        return !requisicao.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requisicao,
                                    HttpServletResponse resposta,
                                    FilterChain cadeia) throws ServletException, IOException {

        long inicio = System.nanoTime();

        try {
            cadeia.doFilter(requisicao, resposta);
        } finally {
            Object padrao = requisicao.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);

            registro.registrar(
                    requisicao.getMethod(),
                    padrao == null ? requisicao.getRequestURI() : padrao.toString(),
                    (System.nanoTime() - inicio) / 1_000_000,
                    resposta.getStatus());
        }
    }
}