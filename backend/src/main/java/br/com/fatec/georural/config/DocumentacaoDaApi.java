package br.com.fatec.georural.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

// US#17, a parte "com documentacao clara". O springdoc le os
// controllers em tempo de execucao e serve OpenAPI 3 em /v3/api-docs,
// com a interface em /swagger-ui.html. Documentacao gerada do codigo
// nao envelhece sozinha -- que e o defeito de toda documentacao escrita
// a mao, e o projeto anterior tinha quatro PDFs desatualizados.
//
// springdoc 3.2.1 e a linha construida sobre o Spring Boot 4.2. As
// linhas 2.x sao para Boot 3 e nao sobem aqui.
@Configuration
public class DocumentacaoDaApi {

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI().info(new Info()
                .title("GeoRural DataHub")
                .version("v1")
                .description("""
                        Catalogo, acervo, execucoes, indicadores, versoes, qualidade,
                        linhagem e comparacao de versoes. Toda lista devolve o envelope
                        de pagina, com os itens em "itens" e a pagina comecando em zero.
                        Todo erro devolve o envelope de erro com codigo de correlacao."""));
    }

    // Cadeia propria, so para as rotas da documentacao, com precedencia
    // sobre a do SecurityConfig. Assim a documentacao abre sem token sem
    // precisar editar a cadeia principal, que esta provada.
    //
    // Isto abre a DESCRICAO da API, nao os dados: toda rota de /api/v1
    // continua exigindo token pela cadeia principal.
    @Bean
    @Order(1)
    public SecurityFilterChain documentacao(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                .authorizeHttpRequests(rotas -> rotas.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .build();
    }
}