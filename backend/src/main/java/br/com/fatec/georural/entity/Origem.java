package br.com.fatec.georural.entity;

// Por onde a acao entrou. Os mesmos valores do CHECK ck_aud_origem.
// Deduzido do claim azp do token, que diz qual cliente do Keycloak
// pediu aquele acesso.
public enum Origem {

    PORTAL,
    API,
    AIRFLOW;

    public static Origem doCliente(String azp) {
        if (azp == null) {
            return API;
        }
        return switch (azp) {
            case "georural-front" -> PORTAL;
            case "georural-airflow" -> AIRFLOW;
            default -> API;
        };
    }
}
