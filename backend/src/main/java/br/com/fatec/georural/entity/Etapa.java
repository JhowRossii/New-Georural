package br.com.fatec.georural.entity;

// As etapas do pipeline, na ordem em que acontecem. A lista e fechada e
// esta igual no CHECK da tabela ETAPA_EXECUCAO: inventar etapa nova
// exige migracao, de proposito.
public enum Etapa {
    INGESTAO,
    VALIDACAO,
    TRATAMENTO,
    CALCULO,
    PUBLICACAO
}
