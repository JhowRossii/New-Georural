package br.com.fatec.georural.entity;

// Valores do CHECK ck_con_periodicidade, na V003. Define tambem qual
// varredura do Airflow processa o conjunto.
public enum Periodicidade {
    DIARIA,
    SEMANAL,
    MENSAL,
    TRIMESTRAL,
    ANUAL,
    SOB_DEMANDA,
    UNICA
}
