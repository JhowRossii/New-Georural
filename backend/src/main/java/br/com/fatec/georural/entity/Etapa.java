package br.com.fatec.georural.entity;

// As etapas do pipeline, na ordem em que acontecem. A lista e fechada e
// esta igual ao CHECK da ETAPA_EXECUCAO: inventar etapa nova exige
// migracao, de proposito.
//
// A ordem da declaracao E a ordem do fluxo -- o OrdemDasEtapas le o
// ordinal para saber qual vem antes. Reordenar aqui muda a regra.
public enum Etapa {

    INGESTAO,
    VALIDACAO,
    TRATAMENTO,
    CALCULO,
    QUALIDADE,
    PUBLICACAO;

    // A publicacao e a unica que NAO entra na cadeia automatica. A US#15
    // a define como ato do gestor: "conferir a qualidade e, SE ela
    // estiver aprovada, publicar". Maquina nenhuma decide isso.
    public boolean automatica() {
        return this != PUBLICACAO;
    }

    public Etapa anterior() {
        return this == INGESTAO ? null : values()[ordinal() - 1];
    }
}