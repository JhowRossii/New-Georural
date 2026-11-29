package br.com.fatec.georural.config;

import br.com.fatec.georural.entity.Operacao;
import br.com.fatec.georural.service.ServicoDeAuditoria;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

// Grava a trilha sozinho, depois que a requisicao termina. Nenhum
// servico precisa chamar nada: basta a rota estar anotada com
// @Auditavel -- e o VerificadorDeRotasAuditadas garante que toda rota
// de escrita esteja.
@Component
public class AuditoriaInterceptor implements HandlerInterceptor {

    private final ServicoDeAuditoria servico;

    public AuditoriaInterceptor(ServicoDeAuditoria servico) {
        this.servico = servico;
    }

    @Override
    public void afterCompletion(HttpServletRequest requisicao, HttpServletResponse resposta,
                                Object manipulador, Exception excecao) {
        try {
            if (!(manipulador instanceof HandlerMethod metodo)) {
                return;
            }

            Auditavel anotacao = metodo.getMethodAnnotation(Auditavel.class);
            if (anotacao == null) {
                return;
            }

            Operacao operacao = anotacao.operacao() == Operacao.DEDUZIR
                    ? Operacao.doMetodoHttp(requisicao.getMethod())
                    : anotacao.operacao();

            servico.registrar(requisicao, resposta.getStatus(),
                    anotacao.entidade(), operacao, ContextoDeAuditoria.capturar());
        } finally {
            // Sempre, mesmo se nada foi auditado: o Tomcat reaproveita a
            // thread e detalhe esquecido aqui reaparece na proxima.
            ContextoDeAuditoria.limpar();
        }
    }
}
