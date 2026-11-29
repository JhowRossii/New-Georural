package br.com.fatec.georural.entity;

// Valores do CHECK ck_con_entrada, na V003.
public enum FormaEntrada {
    UPLOAD,
    API,
    AMBOS;

    public boolean buscaSozinho() {
        return this != UPLOAD;
    }
}
