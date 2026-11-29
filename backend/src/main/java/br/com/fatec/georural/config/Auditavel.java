package br.com.fatec.georural.config;

import br.com.fatec.georural.entity.Operacao;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// Marca um endpoint como auditado e diz o que ele afeta. VerificadorDeRotasAuditadas recusa a subida da
// aplicacao se qualquer rota que altera estado estiver sem esta anotacao.
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Auditavel {

    // Tabela ou recurso afetado, como ele se chama no banco.
    String entidade();

    // Por padrao a operacao vem do metodo HTTP. Informe um valor quando
    // o metodo nao disser a verdade -- um POST que nao grava nada, por
    // exemplo.
    Operacao operacao() default Operacao.DEDUZIR;
}
