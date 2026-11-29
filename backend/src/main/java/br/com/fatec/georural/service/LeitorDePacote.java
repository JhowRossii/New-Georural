package br.com.fatec.georural.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

// Le a lista de arquivos de dentro de um pacote compactado, ate tres
// niveis. Nao toca banco e nao guarda nada: entra um InputStream, sai
// uma lista.
//
// Os limites daqui nao sao zelo excessivo. Um zip de 40 KB pode declarar
// petabytes descomprimidos -- e a "zip bomb" -- e um zip que contem a si
// mesmo nao termina nunca. Entao ha teto de itens, de bytes lidos, de
// conteineres internos e de profundidade, e ao estourar o leitor PARA e
// devolve o que achou, marcando a lista como incompleta. Quem chama
// transforma isso em COM_RESSALVA.
@Component
public class LeitorDePacote {

    private static final Logger log = LoggerFactory.getLogger(LeitorDePacote.class);

    private static final int NIVEL_MAXIMO = 3;
    private static final int MAXIMO_DE_ITENS = 20_000;
    private static final int MAXIMO_DE_CONTEINERES = 500;
    private static final long MAXIMO_DE_BYTES_LIDOS = 50L * 1024 * 1024 * 1024;

    // So ZIP. .gz e .7z sao reconhecidos como pacote na entrada, mas
    // quem decide o que fazer com eles e o Inventario -- este leitor
    // nao sabe abri-los e nao finge que sabe.
    private static final Set<String> CONTEINERES = Set.of("ZIP");

    // "PK\x03\x04" abre um zip com conteudo; "PK\x05\x06" e um zip
    // vazio. Conferir isto nao e preciosismo: o ZipInputStream diante de
    // dados que nao sao zip NAO da erro -- ele devolve zero entradas, e
    // o inventario sairia dizendo "completo, 0 itens" para um arquivo
    // que nem e pacote. Mentira silenciosa e pior que erro.
    private static final byte[] ASSINATURA_COM_CONTEUDO = {0x50, 0x4B, 0x03, 0x04};
    private static final byte[] ASSINATURA_VAZIO = {0x50, 0x4B, 0x05, 0x06};

    public record Item(String caminho, int nivel, String formato, Long tamanhoBytes) {
    }

    public record Inventario(List<Item> itens, boolean completo, String ressalva) {
    }

    public Inventario inventariar(InputStream conteudo, String nomeDoPacote) {
        var acumulador = new Acumulador();

        try {
            lerNivel(conteudo, "", 1, acumulador);
        } catch (IOException falha) {
            log.warn("Falha ao ler o pacote {}: {}", nomeDoPacote, falha.toString());
            return new Inventario(acumulador.itens, false,
                    "A leitura do pacote parou por erro de formato: " + falha.getMessage()
                    + ". Os itens listados sao os que deu para ler antes disso.");
        }

        return new Inventario(acumulador.itens, acumulador.ressalva == null, acumulador.ressalva);
    }

    private void lerNivel(InputStream conteudo, String prefixo, int nivel, Acumulador acumulador)
            throws IOException {

        var espiavel = conteudo instanceof BufferedInputStream pronto
                ? pronto
                : new BufferedInputStream(conteudo, 8192);

        if (!pareceZip(espiavel)) {
            acumulador.ressalvar(prefixo.isEmpty()
                    ? "O arquivo tem extensao de pacote mas nao comeca como um zip. "
                      + "Nada foi listado porque nao ha pacote para abrir."
                    : "O item \"" + prefixo + "\" nao comeca como um zip; o conteudo dele nao foi listado.");
            return;
        }

        // Nao fecha o stream recebido: quem o abriu e quem fecha. Fechar
        // aqui cortaria a leitura do nivel de cima no meio.
        var zip = new ZipInputStream(espiavel);
        ZipEntry entrada;

        while ((entrada = zip.getNextEntry()) != null) {
            if (acumulador.estourou()) {
                return;
            }
            if (entrada.isDirectory()) {
                continue;
            }

            String nome = normalizar(entrada.getName());
            String caminho = prefixo.isEmpty() ? nome : prefixo + "/" + nome;
            String formato = formato(nome);
            Long tamanho = entrada.getSize() < 0 ? null : entrada.getSize();

            // Caminho longo nao cabe na coluna e nao serve de identidade.
            // Melhor registrar o que da e dizer que houve corte do que
            // estourar o insert no meio do lote.
            if (caminho.length() > 700) {
                acumulador.ressalvar("Algum item tem caminho interno maior que 700 caracteres e ficou fora da lista.");
                continue;
            }

            acumulador.registrar(new Item(caminho, nivel, formato, tamanho));

            boolean vaiFundo = formato != null
                    && CONTEINERES.contains(formato)
                    && nivel < NIVEL_MAXIMO
                    && acumulador.podeAbrirConteiner();

            if (vaiFundo) {
                acumulador.conteineres++;
                descerUmNivel(zip, caminho, nivel, acumulador);
            }
        }
    }

    // Copia a entrada para um temporario antes de abrir o nivel de
    // dentro. Abrir um ZipInputStream direto sobre o stream da entrada
    // funciona na teoria e falha na pratica com zip gravado sem tamanho
    // no cabecalho local, que e o caso de quem compacta em streaming.
    private void descerUmNivel(ZipInputStream zipDeFora, String caminho, int nivel,
                               Acumulador acumulador) throws IOException {
        Path temporario = Files.createTempFile("georural-pacote-", ".zip");
        try {
            long copiados = Files.copy(zipDeFora, temporario, StandardCopyOption.REPLACE_EXISTING);
            acumulador.bytesLidos += copiados;

            if (acumulador.estourou()) {
                return;
            }

            try (InputStream dentro = Files.newInputStream(temporario)) {
                lerNivel(dentro, caminho, nivel + 1, acumulador);
            }
        } catch (IOException naoEraZip) {
            // Extensao de contenedor nao garante contenedor valido. O item
            // ja esta na lista; so o conteudo dele e que fica sem detalhe.
            log.debug("Nao deu para abrir {} como pacote: {}", caminho, naoEraZip.toString());
            acumulador.ressalvar("O item \"" + caminho
                    + "\" tem extensao de pacote mas nao pode ser aberto; o conteudo dele nao foi listado.");
        } finally {
            try {
                Files.deleteIfExists(temporario);
            } catch (IOException falha) {
                log.warn("Nao foi possivel apagar o temporario {}: {}", temporario, falha.toString());
            }
        }
    }

    // A especificacao do ZIP manda usar "/" sempre, mas ha empacotador
    // que grava "\\" -- o Compress-Archive do PowerShell e um deles. Sem
    // normalizar, o mesmo arquivo apareceria como "AREA_IMOVEL/x.shp" ou
    // "AREA_IMOVEL\\x.shp" dependendo de quem compactou, e a validacao da
    // US#08 nao acharia o que procura.
    private static String normalizar(String nome) {
        return nome.replace('\\', '/');
    }
    // Espia os quatro primeiros bytes e devolve o stream intacto. Sem
    // isto nao ha como distinguir "zip vazio" de "nao e zip".
    private static boolean pareceZip(BufferedInputStream conteudo) throws IOException {
        conteudo.mark(4);
        byte[] inicio = conteudo.readNBytes(4);
        conteudo.reset();

        return Arrays.equals(inicio, ASSINATURA_COM_CONTEUDO)
                || Arrays.equals(inicio, ASSINATURA_VAZIO);
    }

    private static String formato(String nome) {
        int ponto = nome.lastIndexOf('.');
        if (ponto < 0 || ponto == nome.length() - 1) {
            return null;
        }
        String extensao = nome.substring(ponto + 1).toUpperCase(Locale.ROOT);
        return extensao.length() > 20 ? null : extensao;
    }

    private static final class Acumulador {
        private final List<Item> itens = new ArrayList<>();
        private long bytesLidos;
        private int conteineres;
        private String ressalva;

        void registrar(Item item) {
            if (itens.size() >= MAXIMO_DE_ITENS) {
                ressalvar("O pacote tem mais de " + MAXIMO_DE_ITENS
                        + " arquivos. A lista foi cortada nesse ponto.");
                return;
            }
            itens.add(item);
        }

        boolean podeAbrirConteiner() {
            if (conteineres >= MAXIMO_DE_CONTEINERES) {
                ressalvar("O pacote tem mais de " + MAXIMO_DE_CONTEINERES
                        + " pacotes aninhados. Os seguintes nao foram abertos.");
                return false;
            }
            return true;
        }

        boolean estourou() {
            if (bytesLidos > MAXIMO_DE_BYTES_LIDOS) {
                ressalvar("A leitura passou do limite de tamanho descomprimido e foi interrompida.");
                return true;
            }
            return itens.size() >= MAXIMO_DE_ITENS;
        }

        // Guarda a primeira ressalva. Encadear todas daria um texto que
        // ninguem le, e a primeira e a que explica por que parou.
        void ressalvar(String motivo) {
            if (ressalva == null) {
                ressalva = motivo;
            }
        }
    }
}
