package br.com.fatec.georural.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Liga o interceptador de auditoria em todas as rotas. Ele proprio
// decide o que auditar, pela anotacao @Auditavel.
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuditoriaInterceptor auditoria;

    public WebMvcConfig(AuditoriaInterceptor auditoria) {
        this.auditoria = auditoria;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registro) {
        registro.addInterceptor(auditoria).addPathPatterns("/**");
    }
}
