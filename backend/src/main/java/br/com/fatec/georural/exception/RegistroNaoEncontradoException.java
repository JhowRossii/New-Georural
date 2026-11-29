package br.com.fatec.georural.exception;

public class RegistroNaoEncontradoException extends RuntimeException {

    // "nao existe" em vez de "nao foi encontrado": quem lanca passa o
    // substantivo com artigo ("O conjunto", "A rodada"), e participio
    // concorda em genero -- "A fonte 9 nao foi encontrado" estava errado
    // desde a US#06. Esta forma serve para os dois generos.
    public RegistroNaoEncontradoException(String oQue, Object id) {
        super(oQue + " " + id + " nao existe.");
    }
}
