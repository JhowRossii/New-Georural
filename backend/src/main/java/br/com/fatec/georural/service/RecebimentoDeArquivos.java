package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.ResultadoDoEnvio;
import br.com.fatec.georural.dto.response.SituacaoEnvio;
import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.ConjuntoDados;
import br.com.fatec.georural.entity.SituacaoConjunto;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.ConjuntoDadosRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

// Recebe um arquivo, guarda na zona bruta e registra no acervo.
//
// Nenhum metodo por arquivo lanca excecao: cada um volta com o seu
// desfecho. Foi assim que o projeto anterior derrubava um lote inteiro
// por causa de um arquivo vazio no meio.
@Service
public class RecebimentoDeArquivos {

    private static final Logger log = LoggerFactory.getLogger(RecebimentoDeArquivos.class);

    private static final Pattern COMPETENCIA = Pattern.compile("^\\d{4}(-(0[1-9]|1[0-2]))?$");

    // O pacote do SICAR chega zipado, com os shapefiles dentro. Recusar
    // .zip por nao ser um dos formatos do tipo barraria o caso principal
    // do projeto. Abrir o pacote e tarefa do inventario, mais adiante.
    private static final Set<String> CONTEINERES = Set.of("ZIP", "GZ", "7Z");

    private static final Map<String, String> APELIDOS = Map.of("TIFF", "TIF", "GEOJS", "GEOJSON");

    private final ConjuntoDadosRepository conjuntos;
    private final ArquivoBrutoRepository arquivos;
    private final ArmazenamentoDeObjetos armazenamento;
    private final RegistroDoAcervo registro;

    public RecebimentoDeArquivos(ConjuntoDadosRepository conjuntos,
                                 ArquivoBrutoRepository arquivos,
                                 ArmazenamentoDeObjetos armazenamento,
                                 RegistroDoAcervo registro) {
        this.conjuntos = conjuntos;
        this.arquivos = arquivos;
        this.armazenamento = armazenamento;
        this.registro = registro;
    }

    // Contexto do envio, conferido uma vez. So ids e valores: nenhuma
    // entidade do Hibernate sai daqui.
    //
    // Guardar a entidade do conjunto parecia inofensivo e nao era. O
    // tipo e LAZY, e ler os formatos dele no fluxo por arquivo -- fora
    // de qualquer transacao -- dava LazyInitializationException, que
    // virava HTTP 500 e derrubava o lote inteiro. Entao os formatos
    // aceitos sao resolvidos aqui dentro, de uma vez, e o resto do
    // fluxo nao toca o banco para decidir nada.
    public record Envio(Long conjuntoId, String conjuntoNome, Long usuarioId,
                        String competencia, String tipoNome, List<String> formatosAceitos) {
    }

    @Transactional(readOnly = true)
    public Envio abrir(Long conjuntoId, String competencia, Long usuarioId) {
        if (competencia == null || !COMPETENCIA.matcher(competencia).matches()) {
            throw new RegraDeNegocioException(
                    "Informe a competencia no formato AAAA ou AAAA-MM. "
                    + "Ela e o periodo a que o dado se refere, nao a data de hoje.");
        }

        ConjuntoDados conjunto = conjuntos.findById(conjuntoId)
                .orElseThrow(() -> new RegistroNaoEncontradoException("O conjunto", conjuntoId));

        if (conjunto.getSituacao() != SituacaoConjunto.ATIVO) {
            throw new RegraDeNegocioException(
                    "O conjunto \"" + conjunto.getNome() + "\" esta arquivado e nao recebe dado novo. "
                    + "Reative-o antes de enviar.");
        }

        var tipo = conjunto.getTipo();
        return new Envio(conjunto.getId(), conjunto.getNome(), usuarioId, competencia,
                tipo.getNome(), tipo.listaDeFormatos());
    }

    public ResultadoDoEnvio receber(Envio envio, ArquivoEnviado enviado) {
        String nome = enviado.nome() == null ? "sem-nome" : enviado.nome();
        Path temporario = null;

        // Tudo dentro do try, inclusive as conferencias baratas. Antes a
        // conferencia de formato ficava fora dele e escapava do catch:
        // existia uma rede de seguranca e um caminho passando por fora
        // dela.
        try {
            if (enviado.tamanho() <= 0) {
                return ResultadoDoEnvio.recusado(nome, SituacaoEnvio.ARQUIVO_VAZIO,
                        "O arquivo chegou sem conteudo.");
            }

            String recusaDeFormato = conferirFormato(envio, nome);
            if (recusaDeFormato != null) {
                return ResultadoDoEnvio.recusado(nome, SituacaoEnvio.FORMATO_RECUSADO, recusaDeFormato);
            }

            temporario = Files.createTempFile("georural-", ".bruto");

            // Grava em disco e calcula o hash na mesma passagem. Ler o
            // arquivo duas vezes custaria o dobro num pacote de 2 GB.
            String hash = copiarCalculandoHash(enviado.conteudo(), temporario);
            long tamanho = Files.size(temporario);

            var existente = arquivos.findByConjunto_IdAndCompetenciaAndHash(
                    envio.conjuntoId(), envio.competencia(), hash);

            if (existente.isPresent()) {
                return ResultadoDoEnvio.duplicado(nome, existente.get().getId(), tamanho, hash);
            }

            String chave = chaveDoObjeto(envio, hash, nome);

            // Sobe primeiro, grava depois. Se o banco falhar agora, sobra
            // um objeto orfao -- inofensivo, porque a chave e o hash e um
            // reenvio sobrescreve o mesmo lugar. Na ordem inversa sobraria
            // uma linha apontando para nada, e a tabela passa a mentir.
            armazenamento.guardar(Zona.BRUTA, chave, temporario, enviado.tipoConteudo());

            ArquivoBruto gravado = registro.registrar(envio.conjuntoId(), envio.usuarioId(), nome,
                    hash, tamanho, enviado.tipoConteudo(), envio.competencia(), chave);

            return ResultadoDoEnvio.aceito(nome, gravado.getId(), tamanho, hash);

        } catch (RegraDeNegocioException falha) {
            return ResultadoDoEnvio.recusado(nome, SituacaoEnvio.RECUSADO, falha.getMessage());
        } catch (Exception falha) {
            log.error("Falha inesperada ao receber {}: {}", nome, falha.toString(), falha);
            return ResultadoDoEnvio.recusado(nome, SituacaoEnvio.ERRO,
                    "Falha inesperada ao receber este arquivo.");
        } finally {
            apagar(temporario);
        }
    }

    // Funcao pura: decide com o que o Envio ja trouxe, sem tocar o banco.
    private static String conferirFormato(Envio envio, String nome) {
        String extensao = extensao(nome);

        if (extensao.isEmpty()) {
            return "O arquivo nao tem extensao, entao nao da para saber o formato.";
        }

        if (CONTEINERES.contains(extensao)) {
            return null;
        }

        List<String> aceitos = envio.formatosAceitos();
        String normalizada = APELIDOS.getOrDefault(extensao, extensao);

        if (aceitos == null || aceitos.isEmpty() || aceitos.contains(normalizada)) {
            return null;
        }

        return "O tipo " + envio.tipoNome() + " aceita "
                + String.join(", ", aceitos) + " ou um pacote compactado, e este arquivo e "
                + extensao + ".";
    }

    private static String extensao(String nome) {
        int ponto = nome.lastIndexOf('.');
        return ponto < 0 || ponto == nome.length() - 1
                ? ""
                : nome.substring(ponto + 1).toUpperCase(Locale.ROOT);
    }

    // Legivel para quem abrir o bucket, e sem colisao por construcao: o
    // hash ja e a identidade do conteudo.
    private static String chaveDoObjeto(Envio envio, String hash, String nome) {
        String extensao = extensao(nome);
        return envio.conjuntoId() + "/" + envio.competencia() + "/" + hash
                + (extensao.isEmpty() ? "" : "." + extensao.toLowerCase(Locale.ROOT));
    }

    private static String copiarCalculandoHash(InputStream conteudo, Path destino) throws Exception {
        MessageDigest digestor = digestor();

        try (var entrada = new DigestInputStream(conteudo, digestor)) {
            Files.copy(entrada, destino, StandardCopyOption.REPLACE_EXISTING);
        }

        return HexFormat.of().formatHex(digestor.digest());
    }

    private static MessageDigest digestor() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossivel) {
            throw new IllegalStateException("SHA-256 nao disponivel nesta JVM.", impossivel);
        }
    }

    private static void apagar(Path temporario) {
        if (temporario == null) {
            return;
        }
        try {
            Files.deleteIfExists(temporario);
        } catch (Exception falha) {
            log.warn("Nao foi possivel apagar o temporario {}: {}", temporario, falha.toString());
        }
    }
}
