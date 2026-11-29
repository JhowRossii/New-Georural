package br.com.fatec.georural.entity;

// Os mesmos valores do CHECK ck_aud_operacao, na V002. Enum e tabela
// precisam andar juntos: um valor aqui que o banco nao conhece vira
// ORA-02290 na hora de gravar a auditoria, depois que a acao ja passou.
public enum Operacao {

    INSERT,
    UPDATE,
    DELETE,
    LOGIN,
    LOGOUT,
    DOWNLOAD,
    EXPORT,
    API_ACCESS,

    // Sentinela: nao vai para o banco. Diz ao interceptador para deduzir
    // a operacao pelo metodo HTTP.
    DEDUZIR;

    public static Operacao doMetodoHttp(String metodo) {
        return switch (metodo == null ? "" : metodo.toUpperCase()) {
            case "POST" -> INSERT;
            case "PUT", "PATCH" -> UPDATE;
            case "DELETE" -> DELETE;
            default -> API_ACCESS;
        };
    }
}
