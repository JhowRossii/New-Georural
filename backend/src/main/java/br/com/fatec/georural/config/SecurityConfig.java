package br.com.fatec.georural.config;

import br.com.fatec.georural.security.ConversorDeTokenParaUsuario;
import br.com.fatec.georural.security.EnvelopeDeErroHttp;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

// Matriz de permissao do GeoRural. Cada US que traz rota nova
// acrescenta a linha dela aqui, e so aqui: a tela esconde botao, o que
// e conforto visual, nao seguranca.
//
// As escritas do catalogo seguem a US#06, que e escrita do ponto de
// vista do operador de dados: cadastrar fonte e conjunto, e arquivar
// conjunto que saiu de uso, e trabalho dele. Nao ha aprovacao no meio;
// o controle sobre o que foi feito e a trilha de auditoria. Desativar
// uma fonte inteira continua sendo de gestao, porque para todos os
// conjuntos dela de uma vez. ADMIN alcanca tudo.
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain cadeiaDeSeguranca(HttpSecurity http,
                                          ConversorDeTokenParaUsuario conversor,
                                          EnvelopeDeErroHttp envelope) throws Exception {

        http
                // Sem CSRF porque nao ha sessao nem cookie: a identidade vem
                // no cabecalho Authorization a cada requisicao.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sessao -> sessao
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(rotas -> rotas
                        // Aberto para o Docker e o balanceador saberem se a
                        // aplicacao esta viva sem precisar de credencial.
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        // O Spring redireciona falha para /error. Se essa rota
                        // exigir autenticacao, o 401 dela cobre o erro de
                        // verdade e some com o codigo de correlacao.
                        .requestMatchers("/error").permitAll()

                        // US#11 - a documentacao da API e entregavel
                        // avaliado no desafio. O navegador abre estas
                        // rotas por navegacao direta, sem cabecalho
                        // Authorization, entao atras de autenticacao a
                        // pagina nem chega a carregar. O que elas expoem
                        // e o CONTRATO -- rotas e formatos -- nao o dado:
                        // toda rota de dado continua exigindo token.
                        // Para fechar, apague estas duas linhas.
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**",
                                         "/v3/api-docs.yaml").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**").permitAll()

                        // US#06 - catalogo de fontes e conjuntos.
                        .requestMatchers(HttpMethod.POST, "/api/v1/fontes")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/fontes/*")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/fontes/*/situacao")
                            .hasAnyRole("ADMIN", "GESTOR")

                        .requestMatchers(HttpMethod.POST, "/api/v1/conjuntos/testar-api")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/conjuntos")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/conjuntos/*")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/conjuntos/*/situacao")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")

                        // US#02 - entrada manual de arquivo. Mandar dado novo
                        // e acao de quem opera a plataforma, nao de quem a
                        // consulta: sem esta linha a rota cairia no
                        // anyRequest().authenticated() abaixo e o AUDITOR
                        // poderia escrever no acervo.
                        .requestMatchers(HttpMethod.POST, "/api/v1/conjuntos/*/arquivos")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")

                        // M2.2 e US#03.3 - abrir rodada, reexecutar etapa e
                        // encerrar sao acoes de operacao. Consultar o estado de
                        // uma rodada e dos cinco perfis: o auditor precisa ver
                        // o que rodou sem poder disparar nada.
                        .requestMatchers(HttpMethod.POST, "/api/v1/arquivos/*/processar")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/rodadas/**")
                            .hasAnyRole("ADMIN", "GESTOR", "OPERADOR")

                        // Consultar o catalogo e dos cinco perfis: o
                        // analista e o auditor precisam saber de onde
                        // veio o dado que estao olhando.
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(conversor))
                        .authenticationEntryPoint(envelope::naoAutenticado)
                        .accessDeniedHandler(envelope::acessoNegado))
                .exceptionHandling(erros -> erros
                        .authenticationEntryPoint(envelope::naoAutenticado)
                        .accessDeniedHandler(envelope::acessoNegado));

        return http.build();
    }
}
