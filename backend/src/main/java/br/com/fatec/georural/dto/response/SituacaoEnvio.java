package br.com.fatec.georural.dto.response;

// O desfecho de UM arquivo dentro de um envio. No projeto anterior a
// resposta so dizia "aceito: false", e duplicado era indistinguivel de
// erro -- quem enviava tinha que adivinhar o que houve.
public enum SituacaoEnvio {

    ACEITO,
    // Mesmo conjunto, mesma competencia, mesmos bytes. Nao e erro.
    DUPLICADO,
    FORMATO_RECUSADO,
    ARQUIVO_VAZIO,
    // Regra de negocio barrou: conjunto arquivado, competencia invalida.
    RECUSADO,
    // Falha inesperada. A unica que merece investigacao.
    ERRO
}
