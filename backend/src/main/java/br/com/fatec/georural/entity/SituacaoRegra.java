package br.com.fatec.georural.entity;

// RASCUNHO e o unico estado em que a regra e os parametros ainda podem
// mudar. Depois disso o gatilho do banco congela os dois.
public enum SituacaoRegra {
    RASCUNHO,
    VIGENTE,
    SUBSTITUIDA
}