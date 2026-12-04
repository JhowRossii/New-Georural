package br.com.fatec.georural.dto.response;

// US#30. heapMaximoBytes zero significa "sem teto declarado", e a tela
// esconde a barra em vez de dividir por zero.
public record RecursosResponse(Processador processador, Memoria memoria,
                               Disco disco, Acervo acervo) {

    public record Processador(double usoProcessoPct) {
    }

    public record Memoria(long heapUsadoBytes, long heapMaximoBytes) {
    }

    public record Disco(double usoPct) {
    }

    public record Acervo(long bytes, long arquivos, long membros) {
    }
}