
package br.com.fatec.georural.config;

import br.com.fatec.georural.security.ConversorDeTokenParaUsuario;
import br.com.fatec.georural.security.EnvelopeDeErroHttp;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String ADMIN = "ADMIN";
    private static final String GESTOR = "GESTOR";
    private static final String OPERADOR = "OPERADOR";
    private static final String ANALISTA = "ANALISTA";
    private static final String AUDITOR = "AUDITOR";

    private static final String[] TODOS_OS_PERFIS = {
            ADMIN,
            GESTOR,
            OPERADOR,
            ANALISTA,
            AUDITOR
    };

    private static final String[] PERFIS_OPERACAO = {
            ADMIN,
            GESTOR,
            OPERADOR
    };

    private static final String[] PERFIS_GESTAO = {
            ADMIN,
            GESTOR
    };

    private static final String[] PERFIS_AUDITORIA = {
            ADMIN,
            AUDITOR
    };

    @Bean
    SecurityFilterChain cadeiaDeSeguranca(
            HttpSecurity http,
            ConversorDeTokenParaUsuario conversor,
            EnvelopeDeErroHttp envelope
    ) throws Exception {

        http

                // A autenticacao utiliza token JWT.
                // Nao existe sessao HTTP para o usuario.
                .csrf(csrf -> csrf.disable())

                .sessionManagement(sessao -> sessao
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(rotas -> rotas

                        // ==========================================
                        // ROTAS PUBLICAS
                        // ==========================================

                        // Verificacao de disponibilidade da API.
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/health/**"
                        ).permitAll()

                        // Preserva o tratamento de erros do Spring.
                        .requestMatchers("/error")
                        .permitAll()

                        // Documentacao publica da API.
                        // Nenhum endpoint de dados e liberado aqui.
                        .requestMatchers(
                                "/v3/api-docs",
                                "/v3/api-docs/**",
                                "/v3/api-docs.yaml",
                                "/swagger-ui.html",
                                "/swagger-ui/**"
                        ).permitAll()


                        // ==========================================
                        // US#13 - USUARIO AUTENTICADO
                        // ==========================================

                        // Todos os perfis podem consultar seus
                        // proprios dados e permissoes.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/usuario-atual"
                        ).hasAnyRole(TODOS_OS_PERFIS)


                        // ==========================================
                        // US#31 - ADMINISTRACAO DE USUARIOS
                        // ==========================================

                        // Listagem, cadastro, edicao, perfis,
                        // desativacao, reativacao e convites.
                        .requestMatchers(
                                "/api/v1/usuarios",
                                "/api/v1/usuarios/**"
                        ).hasRole(ADMIN)


                        // ==========================================
                        // US#30 - MONITORAMENTO DA PLATAFORMA
                        // ==========================================

                        // Saude, recursos, desempenho e erros.
                        .requestMatchers(
                                "/api/v1/monitoramento",
                                "/api/v1/monitoramento/**"
                        ).hasRole(ADMIN)

                        // Demais endpoints do Actuator.
                        .requestMatchers(
                                "/actuator",
                                "/actuator/**"
                        ).hasRole(ADMIN)


                        // ==========================================
                        // US#20 - AUDITORIA
                        // ==========================================

                        // Consulta do historico de acoes.
                        // Protege tambem o futuro endpoint
                        // de consulta da auditoria.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/auditoria",
                                "/api/v1/auditoria/**"
                        ).hasAnyRole(PERFIS_AUDITORIA)


                        // ==========================================
                        // US#06 - CATALOGO DE FONTES
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/fontes"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/fontes"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/fontes/*"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        // Desativar ou reativar uma fonte inteira
                        // continua sendo uma operacao de gestao.
                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/api/v1/fontes/*/situacao"
                        ).hasAnyRole(PERFIS_GESTAO)


                        // ==========================================
                        // US#06 - CATALOGO DE CONJUNTOS
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/conjuntos",
                                "/api/v1/tipos-conjunto"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/conjuntos/testar-api"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/conjuntos"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/conjuntos/*"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/api/v1/conjuntos/*/situacao"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // US#02 E US#07 - INGESTAO MANUAL
                        // ==========================================

                        // Consulta dos arquivos de um conjunto.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/conjuntos/*/arquivos"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        // Upload de novos arquivos.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/conjuntos/*/arquivos"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // US#29 - INGESTAO POR API
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/conjuntos/*/coletar"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // US#03 - ACERVO DE ARQUIVOS
                        // US#08 - QUARENTENA
                        // US#33 - RASTREABILIDADE
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/arquivos/*",
                                "/api/v1/arquivos/*/download",
                                "/api/v1/arquivos/*/quarentena",
                                "/api/v1/arquivos/*/conteudo"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/arquivos/*/processar"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // US#34 - PROCESSAMENTO EM LOTE
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/lotes/pendentes"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/lotes/processar"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // US#10 - PIPELINE E RODADAS
                        // ==========================================

                        // Consulta de rodada, tratamento e
                        // registros enviados para quarentena.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/rodadas/*",
                                "/api/v1/rodadas/*/quarentena",
                                "/api/v1/rodadas/*/tratamento"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        // Executar cadeia de processamento.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/rodadas/*/executar"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        // Reexecutar uma etapa especifica.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/rodadas/*/etapas/*/reexecutar"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        // Encerrar uma rodada.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/rodadas/*/encerrar"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // US#01, US#09 E US#32
                        // TRATAMENTO GEOGRAFICO
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/limites"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/rodadas/*/limite"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // CALCULO DOS INDICADORES AMBIENTAIS
                        //
                        // US#04 - IAE
                        // US#12 - IRL
                        // US#22 - ICV
                        // US#23 - IAPP
                        // US#24 - ISAP
                        // US#25 - IDesmat
                        // US#26 - IFC
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/rodadas/*/indicadores/iae",
                                "/api/v1/rodadas/*/indicadores/*/calcular"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // US#14 - REGRAS E PARAMETROS
                        // ==========================================

                        // Consulta das regras e de seu historico.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/regras",
                                "/api/v1/regras/*",
                                "/api/v1/regras/*/vigente"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        // Criar uma nova regra.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/regras"
                        ).hasAnyRole(PERFIS_GESTAO)

                        // Promover uma regra para vigente.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/regras/*/promover"
                        ).hasAnyRole(PERFIS_GESTAO)


                        // ==========================================
                        // US#15 - QUALIDADE E PUBLICACAO
                        // ==========================================

                        // Consulta das versoes e da qualidade.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/versoes",
                                "/api/v1/versoes/*",
                                "/api/v1/versoes/*/qualidade"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        // Publicar uma versao.
                        // Apenas ADMIN e GESTOR.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/versoes/*/publicar"
                        ).hasAnyRole(PERFIS_GESTAO)


                        // ==========================================
                        // US#16 - LINHAGEM
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/versoes/*/linhagem"
                        ).hasAnyRole(TODOS_OS_PERFIS)


                        // ==========================================
                        // US#18 - CONSULTA DOS INDICADORES
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/indicadores/resultados",
                                "/api/v1/indicadores/series",
                                "/api/v1/indicadores/filtros",
                                "/api/v1/versoes/*/resultados"
                        ).hasAnyRole(TODOS_OS_PERFIS)


                        // ==========================================
                        // US#19 - COMPARACAO DE VERSOES
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/versoes/comparar"
                        ).hasAnyRole(TODOS_OS_PERFIS)


                        // ==========================================
                        // US#21 - INDICADORES POR MUNICIPIO
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/indicadores/*/municipios"
                        ).hasAnyRole(TODOS_OS_PERFIS)

                        // Carregar os dados dos municipios.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/municipios/carregar"
                        ).hasAnyRole(PERFIS_OPERACAO)

                        // Associar os imoveis aos municipios.
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/rodadas/*/municipios/atribuir"
                        ).hasAnyRole(PERFIS_OPERACAO)


                        // ==========================================
                        // US#05 - MAPA GEOGRAFICO
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/mapa/*"
                        ).hasAnyRole(TODOS_OS_PERFIS)


                        // ==========================================
                        // US#27 - EXPORTACAO DOS RESULTADOS
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/versoes/*/download"
                        ).hasAnyRole(TODOS_OS_PERFIS)


                        // ==========================================
                        // US#28 - PAINEL DE OPERACAO
                        // ==========================================

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/operacao/resumo",
                                "/api/v1/operacao/execucoes"
                        ).hasAnyRole(TODOS_OS_PERFIS)


                        // ==========================================
                        // SEGURANCA POR PADRAO
                        // ==========================================

                        // Toda rota que nao possuir uma permissao
                        // explicitamente definida sera bloqueada.
                        .anyRequest().denyAll()
                )


                // ==============================================
                // AUTENTICACAO JWT - KEYCLOAK
                // ==============================================

                .oauth2ResourceServer(oauth -> oauth

                        .jwt(jwt -> jwt
                                .jwtAuthenticationConverter(conversor)
                        )

                        .authenticationEntryPoint(
                                envelope::naoAutenticado
                        )

                        .accessDeniedHandler(
                                envelope::acessoNegado
                        )
                )


                // ==============================================
                // TRATAMENTO PADRONIZADO DE ERROS
                // ==============================================

                .exceptionHandling(erros -> erros

                        .authenticationEntryPoint(
                                envelope::naoAutenticado
                        )

                        .accessDeniedHandler(
                                envelope::acessoNegado
                        )
                );

        return http.build();
    }
}
