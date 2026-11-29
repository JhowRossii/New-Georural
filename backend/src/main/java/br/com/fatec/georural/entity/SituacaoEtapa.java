package br.com.fatec.georural.entity;

// Os quatro estados de uma tentativa de etapa. Nada mais -- a decisao
// D5 do marco zero fixa esta lista.
//
// COM_RESSALVA existe porque "passou, mas separou registro em
// quarentena" nao e sucesso limpo nem falha: tratar isso como sucesso
// esconde o problema, e como falha para o pipeline sem motivo.
public enum SituacaoEtapa {
    EM_ANDAMENTO,
    CONCLUIDA,
    COM_RESSALVA,
    FALHOU;

    public boolean encerrada() {
        return this != EM_ANDAMENTO;
    }

    public boolean deixaSeguir() {
        return this == CONCLUIDA || this == COM_RESSALVA;
    }
}
