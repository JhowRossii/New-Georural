package br.com.fatec.georural.exception;

import br.com.fatec.georural.config.CorrelacaoFilter;
import br.com.fatec.georural.dto.ErroResposta;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.stream.Collectors;

// Erros que nascem dentro do Spring MVC. Os que nascem na cadeia de filtros
// (401 e 403 do proprio Spring Security) sao tratados pelo EnvelopeDeErroHttp.
@RestControllerAdvice
public class TratadorDeErros {

    private static final Logger log = LoggerFactory.getLogger(TratadorDeErros.class);

    private final br.com.fatec.georural.service.RegistroDeRequisicoes registro;

    public TratadorDeErros(br.com.fatec.georural.service.RegistroDeRequisicoes registro) {
        this.registro = registro;
    }

    // AccessDeniedException lancada dentro de um controller e RuntimeException
    // como qualquer outra: sem este tratador ela cai no generico e volta 500.
    // No projeto anterior isso fez o cliente do Airflow repetir tres vezes uma
    // chamada que jamais seria permitida, porque 5xx para ele e falha
    // temporaria.
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErroResposta> acessoNegado(AccessDeniedException excecao,
                                                     HttpServletRequest requisicao) {
        log.warn("403 {} {} -> {}", requisicao.getMethod(), requisicao.getRequestURI(),
                excecao.getMessage());
        return montar(HttpStatus.FORBIDDEN, "Seu perfil nao permite esta operacao.", requisicao);
    }

    // Campo invalido. A mensagem lista o que esta errado, campo por
    // campo: o requisito do projeto e que o erro diga o que aconteceu,
    // e "dados invalidos" nao diz nada a quem esta preenchendo.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErroResposta> campoInvalido(MethodArgumentNotValidException excecao,
                                                      HttpServletRequest requisicao) {
        String detalhe = excecao.getBindingResult().getFieldErrors().stream()
                .map(erro -> rotulo(erro) + ": " + erro.getDefaultMessage())
                .distinct()
                .collect(Collectors.joining(" "));

        log.warn("400 {} {} -> {}", requisicao.getMethod(), requisicao.getRequestURI(), detalhe);
        return montar(HttpStatus.BAD_REQUEST, detalhe, requisicao);
    }

    // JSON malformado ou valor fora do dominio de um enum.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErroResposta> corpoIlegivel(HttpMessageNotReadableException excecao,
                                                      HttpServletRequest requisicao) {
        log.warn("400 {} {} -> corpo ilegivel: {}", requisicao.getMethod(),
                requisicao.getRequestURI(), excecao.getMessage());
        return montar(HttpStatus.BAD_REQUEST,
                "O conteudo enviado nao pode ser lido. Confira os valores dos campos de escolha.",
                requisicao);
    }

    // Rota que nao existe. Sem este tratador ela cai no generico e sai
    // 500, dizendo "erro inesperado" quando o inesperado foi so o
    // endereco estar errado. 500 ainda faz cliente automatico repetir a
    // chamada, achando que e falha passageira.
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErroResposta> rotaInexistente(NoResourceFoundException excecao,
                                                        HttpServletRequest requisicao) {
        log.warn("404 {} {} -> rota nao existe", requisicao.getMethod(),
                requisicao.getRequestURI());
        return montar(HttpStatus.NOT_FOUND,
                "Esta rota nao existe nesta versao da API.", requisicao);
    }

    // Rota certa, verbo errado.
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErroResposta> metodoNaoSuportado(
            HttpRequestMethodNotSupportedException excecao, HttpServletRequest requisicao) {
        log.warn("405 {} {} -> metodo nao suportado", requisicao.getMethod(),
                requisicao.getRequestURI());
        return montar(HttpStatus.METHOD_NOT_ALLOWED,
                "Esta rota nao aceita " + requisicao.getMethod() + ".", requisicao);
    }

    @ExceptionHandler(RegistroNaoEncontradoException.class)
    public ResponseEntity<ErroResposta> naoEncontrado(RegistroNaoEncontradoException excecao,
                                                      HttpServletRequest requisicao) {
        log.warn("404 {} {} -> {}", requisicao.getMethod(), requisicao.getRequestURI(),
                excecao.getMessage());
        return montar(HttpStatus.NOT_FOUND, excecao.getMessage(), requisicao);
    }

    // Regra do dominio. A mensagem foi escrita para a tela, entao vai
    // inteira -- diferente da excecao desconhecida, que fica no log.
    @ExceptionHandler({RegraDeNegocioException.class, IllegalStateException.class})
    public ResponseEntity<ErroResposta> regraDeNegocio(RuntimeException excecao,
                                                       HttpServletRequest requisicao) {
        log.warn("409 {} {} -> {}", requisicao.getMethod(), requisicao.getRequestURI(),
                excecao.getMessage());
        return montar(HttpStatus.CONFLICT, excecao.getMessage(), requisicao);
    }

    // O banco barrou algo que a aplicacao deixou passar. Nao e erro do
    // usuario em sentido estrito, mas tambem nao e 500: o pedido
    // conflita com o que ja esta gravado. O detalhe do Oracle fica no
    // log, nunca na resposta.
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErroResposta> conflitoNoBanco(DataIntegrityViolationException excecao,
                                                        HttpServletRequest requisicao) {
        log.error("409 {} {} -> restricao do banco violada", requisicao.getMethod(),
                requisicao.getRequestURI(), excecao);
        return montar(HttpStatus.CONFLICT,
                "Este cadastro conflita com um registro que ja existe. "
                + "Informe o codigo desta mensagem ao suporte.", requisicao);
    }

    // "conjuntoRequest.apiEndpoint" nao diz nada a quem preenche;
    // "apiEndpoint" ja diz.
    private static String rotulo(FieldError erro) {
        String campo = erro.getField();
        int ponto = campo.lastIndexOf('.');
        return ponto < 0 ? campo : campo.substring(ponto + 1);
    }

    // Ultima linha. Nunca devolve getMessage() de excecao desconhecida: o texto
    // pode conter detalhe interno. O que acontece fica no log, com o codigo.
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErroResposta> erroInesperado(Exception excecao,
                                                       HttpServletRequest requisicao) {
        log.error("500 {} {} -> {}", requisicao.getMethod(), requisicao.getRequestURI(),
                excecao.toString(), excecao);
        return montar(HttpStatus.INTERNAL_SERVER_ERROR,
                "Erro inesperado. Informe o codigo desta mensagem ao suporte.", requisicao);
    }

    // US#30: todo erro do MVC passa por aqui, entao este e o unico
    // ponto que precisa alimentar a tela de erros recentes.
    private ResponseEntity<ErroResposta> montar(HttpStatus status, String mensagem,
                                                HttpServletRequest requisicao) {
        registro.registrarErro(requisicao.getMethod(), requisicao.getRequestURI(),
                status.value(), mensagem, status.getReasonPhrase());

        return ResponseEntity.status(status).body(new ErroResposta(
                status.value(),
                status.getReasonPhrase(),
                mensagem,
                requisicao.getRequestURI(),
                MDC.get(CorrelacaoFilter.CHAVE_MDC),
                Instant.now()));
    }
}