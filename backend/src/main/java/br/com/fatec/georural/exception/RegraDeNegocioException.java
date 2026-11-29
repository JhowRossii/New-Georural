package br.com.fatec.georural.exception;

// Pedido bem formado que esbarra numa regra do dominio: nome repetido,
// fonte desativada, transicao de situacao que nao existe. Vira 409, e a
// mensagem vai inteira para a tela -- ela foi escrita para ser lida por
// quem esta cadastrando, nao por quem le log.
public class RegraDeNegocioException extends RuntimeException {

    public RegraDeNegocioException(String mensagem) {
        super(mensagem);
    }
}
