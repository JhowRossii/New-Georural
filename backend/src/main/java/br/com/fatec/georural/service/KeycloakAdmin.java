package br.com.fatec.georural.service;

import br.com.fatec.georural.exception.RegraDeNegocioException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

// US#31. Criar usuario so no banco produz conta que nao consegue
// entrar. Entao: ou o Keycloak esta configurado, ou a rota recusa
// dizendo o que falta -- nunca meio usuario.
@Service
public class KeycloakAdmin {

    private final RestClient http = RestClient.builder().build();

    private final String base;
    private final String realm;
    private final String clientId;
    private final String clientSecret;

    public KeycloakAdmin(
            @Value("${georural.keycloak.admin.url:}") String base,
            @Value("${georural.keycloak.admin.realm:georural}") String realm,
            @Value("${georural.keycloak.admin.client-id:}") String clientId,
            @Value("${georural.keycloak.admin.client-secret:}") String clientSecret) {

        this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        this.realm = realm;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public boolean configurado() {
        return !base.isBlank() && !clientId.isBlank() && !clientSecret.isBlank();
    }

    private void exigirConfigurado() {
        if (!configurado()) {
            throw new RegraDeNegocioException(
                    "A gestao de contas no Keycloak nao esta configurada. Defina "
                    + "georural.keycloak.admin.url, .client-id e .client-secret no .env "
                    + "do backend, com um client de service account que tenha o papel "
                    + "manage-users do realm-management.");
        }
    }

    private String token() {
        exigirConfigurado();

        MultiValueMap<String, String> corpo = new LinkedMultiValueMap<>();
        corpo.add("grant_type", "client_credentials");
        corpo.add("client_id", clientId);
        corpo.add("client_secret", clientSecret);

        Map<?, ?> resposta = http.post()
                .uri(base + "/realms/" + realm + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(corpo)
                .retrieve()
                .body(Map.class);

        Object acesso = resposta == null ? null : resposta.get("access_token");

        if (acesso == null) {
            throw new RegraDeNegocioException("O Keycloak nao devolveu um token de administracao.");
        }

        return acesso.toString();
    }

    // Devolve o id da conta criada, lido do cabecalho Location.
    public String criar(String nome, String email) {
        String bearer = token();

        var resposta = http.post()
                .uri(base + "/admin/realms/" + realm + "/users")
                .header("Authorization", "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "username", email,
                        "email", email,
                        "firstName", nome,
                        "enabled", true,
                        "emailVerified", false,
                        "requiredActions", List.of("UPDATE_PASSWORD")))
                .retrieve()
                .toBodilessEntity();

        URI local = resposta.getHeaders().getLocation();

        if (local == null) {
            throw new RegraDeNegocioException(
                    "O Keycloak aceitou a criacao mas nao informou o identificador da conta.");
        }

        String caminho = local.getPath();
        return caminho.substring(caminho.lastIndexOf('/') + 1);
    }

    public void definirHabilitado(String keycloakId, boolean habilitado) {
        http.put()
                .uri(base + "/admin/realms/" + realm + "/users/" + keycloakId)
                .header("Authorization", "Bearer " + token())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("enabled", habilitado))
                .retrieve()
                .toBodilessEntity();
    }

    public void reenviarConvite(String keycloakId) {
        http.put()
                .uri(base + "/admin/realms/" + realm + "/users/" + keycloakId
                        + "/execute-actions-email")
                .header("Authorization", "Bearer " + token())
                .contentType(MediaType.APPLICATION_JSON)
                .body(List.of("UPDATE_PASSWORD"))
                .retrieve()
                .toBodilessEntity();
    }

    // Para a tela de divergencias: quem existe no realm.
    @SuppressWarnings("unchecked")
    public Set<String> identificadores() {
        List<Map<String, Object>> contas = http.get()
                .uri(base + "/admin/realms/" + realm + "/users?max=1000")
                .header("Authorization", "Bearer " + token())
                .retrieve()
                .body(List.class);

        return contas == null ? Set.of() : contas.stream()
                .map(c -> String.valueOf(c.get("id")))
                .collect(Collectors.toSet());
    }
}