package br.com.fatec.georural.entity;

import java.util.Set;

// Valores do CHECK ck_con_situacao, como a V008 o deixou.
//
// Dois estados porque cadastro de conjunto nao passa por aprovacao: o
// conjunto nasce valendo, e arquivar e o jeito de aposenta-lo sem
// apagar o cadastro nem a trilha do que ja foi ingerido por ele.
public enum SituacaoConjunto {

    ATIVO,
    ARQUIVADO;

    public Set<SituacaoConjunto> destinos() {
        return this == ATIVO ? Set.of(ARQUIVADO) : Set.of(ATIVO);
    }

    public boolean aceita(SituacaoConjunto destino) {
        return destinos().contains(destino);
    }

    // Conjunto aposentado nao se edita: reative antes, para que a
    // mudanca aconteca sobre um cadastro que alguem ainda usa.
    public boolean editavel() {
        return this == ATIVO;
    }
}
