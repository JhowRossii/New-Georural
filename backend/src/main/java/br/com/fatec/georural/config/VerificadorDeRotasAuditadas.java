package br.com.fatec.georural.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

// A garantia de que a auditoria nao depende de ninguem lembrar.
//
// Na subida, percorre todas as rotas do projeto. Se alguma alterar
// estado (POST, PUT, PATCH, DELETE) sem @Auditavel, a aplicacao nao
// sobe e o log diz exatamente qual metodo esta descoberto.
//
// No projeto anterior a trilha tinha buracos porque a chamada de
// auditoria era manual: quem escrevia endpoint novo precisava lembrar,
// e um dia nao lembrou. Aqui o esquecimento aparece na primeira vez que
// se tenta rodar, nao meses depois numa conferencia.
@Component
public class VerificadorDeRotasAuditadas {

    private static final Logger log = LoggerFactory.getLogger(VerificadorDeRotasAuditadas.class);

    private static final String PACOTE = "br.com.fatec.georural";

    // Buscado pelo nome, nao pelo tipo: o Actuator registra um segundo
    // RequestMappingHandlerMapping (controllerEndpointHandlerMapping)
    // para as rotas dele, e pedir o tipo deixa o Spring sem saber qual
    // entregar. Este e o mapeamento das rotas da aplicacao.
    private static final String MAPEAMENTO = "requestMappingHandlerMapping";

    private static final Set<RequestMethod> ALTERAM_ESTADO = Set.of(
            RequestMethod.POST, RequestMethod.PUT,
            RequestMethod.PATCH, RequestMethod.DELETE);

    @EventListener
    public void conferir(ContextRefreshedEvent evento) {
        ApplicationContext contexto = evento.getApplicationContext();

        if (!contexto.containsBean(MAPEAMENTO)) {
            return;
        }

        Map<RequestMappingInfo, HandlerMethod> rotas =
                contexto.getBean(MAPEAMENTO, RequestMappingHandlerMapping.class)
                        .getHandlerMethods();

        Set<String> descobertas = new TreeSet<>();
        int auditadas = 0;

        for (Map.Entry<RequestMappingInfo, HandlerMethod> rota : rotas.entrySet()) {
            HandlerMethod metodo = rota.getValue();

            if (!metodo.getBeanType().getName().startsWith(PACOTE)) {
                continue;
            }

            if (metodo.hasMethodAnnotation(Auditavel.class)) {
                auditadas++;
                continue;
            }

            Set<RequestMethod> verbos = rota.getKey().getMethodsCondition().getMethods();

            if (verbos.stream().anyMatch(ALTERAM_ESTADO::contains)) {
                descobertas.add(rota.getKey() + " -> "
                        + metodo.getBeanType().getSimpleName() + "."
                        + metodo.getMethod().getName() + "()");
            }
        }

        if (!descobertas.isEmpty()) {
            throw new IllegalStateException(
                    "Estas rotas alteram estado e nao estao auditadas. "
                    + "Anote cada uma com @Auditavel antes de subir: "
                    + String.join("; ", descobertas));
        }

        log.info("Auditoria conferida: {} rotas auditadas, nenhuma rota de escrita descoberta.",
                auditadas);
    }
}
