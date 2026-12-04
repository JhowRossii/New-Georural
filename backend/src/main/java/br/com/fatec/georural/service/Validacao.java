package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.esquema.CamadaEsperada;
import br.com.fatec.georural.dto.esquema.CampoEsperado;
import br.com.fatec.georural.dto.esquema.EsquemaDoTipo;
import br.com.fatec.georural.entity.RegraDeValidacao;
import br.com.fatec.georural.service.leitura.Amostra;
import br.com.fatec.georural.service.leitura.Numeros;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Aplica o tip_esquema sobre as amostras lidas do arquivo. Nao toca
// banco e nao guarda estado: entram amostras e um esquema, sai uma lista
// de reprovacoes.
@Component
public class Validacao {

    // Teto de reprovacoes por rodada. O shapefile de embargos do IBAMA
    // tem 16.224 registros invalidos de 92.222 -- gravar tudo encheria a
    // tabela e a tela sem dizer nada que as primeiras mil ja nao digam.
    private static final int TETO_DE_REPROVACOES = 5_000;

    public record Resultado(List<Reprovacao> reprovacoes, int aprovados,
                            boolean completo, String ressalva) {
    }

    public static boolean apto(Resultado resultado, List<Amostra> amostras,
                               EsquemaDoTipo esquema, String ressalva) {
        var nomes = new java.util.HashSet<String>();
        return resultado.aprovados() > 0 && resultado.completo() && ressalva == null
                && resultado.reprovacoes().stream().allMatch(r -> r.linha() != null)
                && amostras.stream().filter(a -> esquema.camada(a.camada()).isPresent())
                    .allMatch(a -> a.completa() && a.ressalva() == null
                        && a.registros().size() == a.totalDeRegistros()
                        && nomes.add(a.camada().toUpperCase(java.util.Locale.ROOT)));
    }

    public Resultado conferir(List<Amostra> amostras, EsquemaDoTipo esquema) {
        var reprovacoes = new ArrayList<Reprovacao>();
        int aprovados = 0;

        // Camada obrigatoria que nao apareceu no arquivo. Conferido pelo
        // esquema, nao pelo arquivo: e justamente a ausencia que importa.
        for (CamadaEsperada esperada : esquema.camadas() == null ? List.<CamadaEsperada>of() : esquema.camadas()) {
            if (esperada.obrigatoria() && achar(amostras, esperada).isEmpty()) {
                reprovacoes.add(Reprovacao.daCamada(esperada.nome(), RegraDeValidacao.CAMADA_AUSENTE,
                        "O arquivo nao traz a camada \"" + esperada.nome()
                        + "\", que este tipo de conjunto exige."));
            }
        }

        for (Amostra amostra : amostras) {
            Optional<CamadaEsperada> esperada = esquema.camada(amostra.camada());
            if (esperada.isEmpty()) {
                // Camada que o esquema nao descreve nao e erro: o pacote do
                // SICAR traz tres camadas e cada tipo de conjunto se
                // interessa por uma. Reprovar as outras seria reprovar o
                // pacote por ter vindo completo.
                continue;
            }
            aprovados += conferirCamada(amostra, esperada.get(), esquema, reprovacoes);

            if (reprovacoes.size() >= TETO_DE_REPROVACOES) {
                return new Resultado(reprovacoes, aprovados, false,
                        "A validacao parou em " + TETO_DE_REPROVACOES
                        + " reprovacoes. Corrija as que aparecem e rode de novo para ver o resto.");
            }
        }

        return new Resultado(reprovacoes, aprovados, true, null);
    }

    private int conferirCamada(Amostra amostra, CamadaEsperada esperada,
                               EsquemaDoTipo esquema, List<Reprovacao> reprovacoes) {

        if (amostra.ressalva() != null && amostra.campos().isEmpty()) {
            reprovacoes.add(Reprovacao.daCamada(amostra.camada(),
                    RegraDeValidacao.NAO_FOI_POSSIVEL_LER, amostra.ressalva()));
            return 0;
        }

        int antesDaCamada = reprovacoes.size();
        if (!amostra.completa() || amostra.ressalva() != null || amostra.registros().isEmpty()) {
            reprovacoes.add(Reprovacao.daCamada(amostra.camada(),
                    RegraDeValidacao.NAO_FOI_POSSIVEL_LER,
                    amostra.ressalva() != null ? amostra.ressalva() : "Camada incompleta ou sem registros."));
            return 0;
        }
        conferirSrs(amostra, esquema, reprovacoes);
        conferirGeometria(amostra, esperada, reprovacoes);
        conferirCampos(amostra, esperada, reprovacoes);
        if (reprovacoes.size() != antesDaCamada) return 0;

        int aprovados = 0;
        int linha = 0;

        for (Map<String, String> registro : amostra.registros()) {
            linha++;
            int antes = reprovacoes.size();

            conferirValores(amostra, esperada, registro, linha, reprovacoes);
            conferirCoordenada(amostra, esperada, esquema, registro, linha, reprovacoes);

            if (reprovacoes.size() == antes) {
                aprovados++;
            }
            if (reprovacoes.size() >= TETO_DE_REPROVACOES) {
                break;
            }
        }
        return aprovados;
    }

    private void conferirSrs(Amostra amostra, EsquemaDoTipo esquema, List<Reprovacao> reprovacoes) {
        if (amostra.srs() == null || esquema.srsAceitos() == null || esquema.srsAceitos().isEmpty()) {
            return;
        }
        if (!esquema.aceitaSrs(amostra.srs())) {
            reprovacoes.add(new Reprovacao(amostra.camada(), null, RegraDeValidacao.SRS_INESPERADO,
                    null, String.valueOf(amostra.srs()),
                    "A camada esta no sistema de referencia EPSG " + amostra.srs()
                    + " e este tipo aceita " + esquema.srsAceitos()
                    + ". Reprojetar antes de usar, senao os poligonos saem do lugar.",
                    null, null));
        }
    }

    private void conferirGeometria(Amostra amostra, CamadaEsperada esperada,
                                   List<Reprovacao> reprovacoes) {
        if (amostra.geometria() == null || esperada.geometrias() == null
                || esperada.geometrias().isEmpty()) {
            return;
        }
        boolean aceita = esperada.geometrias().stream()
                .anyMatch(g -> g.equalsIgnoreCase(amostra.geometria()));

        if (!aceita) {
            reprovacoes.add(new Reprovacao(amostra.camada(), null,
                    RegraDeValidacao.GEOMETRIA_INESPERADA, null, amostra.geometria(),
                    "A camada traz geometria do tipo " + amostra.geometria()
                    + " e este tipo de conjunto espera " + String.join(" ou ", esperada.geometrias()) + ".",
                    null, null));
        }
    }

    private void conferirCampos(Amostra amostra, CamadaEsperada esperada,
                                List<Reprovacao> reprovacoes) {
        if (esperada.campos() == null) {
            return;
        }
        for (CampoEsperado campo : esperada.campos()) {
            if (!campo.obrigatorio()) {
                continue;
            }
            if (!amostra.temCampo(campo.nome())) {
                reprovacoes.add(new Reprovacao(amostra.camada(), null,
                        RegraDeValidacao.CAMPO_AUSENTE, campo.nome(), null,
                        "A camada \"" + amostra.camada() + "\" nao tem o campo \""
                        + campo.nome() + "\". Os campos que ela traz sao: "
                        + String.join(", ", amostra.campos()) + ".",
                        null, null));
                continue;
            }

            String tipoNoArquivo = amostra.tiposDeclarados().get(nomeReal(amostra, campo.nome()));
            if (tipoNoArquivo == null) {
                continue;
            }
            String tipoEsperado = switch (campo.tipo()) {
                case NUMERO -> "NUMERO";
                case NUMERO_EM_TEXTO, TEXTO -> "TEXTO";
                case DATA, DATA_HORA -> "DATA";
                case LOGICO -> "LOGICO";
            };
            if (!tipoNoArquivo.equals(tipoEsperado)) {
                reprovacoes.add(new Reprovacao(amostra.camada(), null,
                        RegraDeValidacao.TIPO_INESPERADO, campo.nome(), tipoNoArquivo,
                        "O campo \"" + campo.nome() + "\" veio como " + tipoNoArquivo
                        + " e este tipo o espera como " + tipoEsperado + ".",
                        null, null));
            }
        }
    }

    private void conferirValores(Amostra amostra, CamadaEsperada esperada,
                                 Map<String, String> registro, int linha,
                                 List<Reprovacao> reprovacoes) {
        if (esperada.campos() == null) {
            return;
        }

        for (CampoEsperado campo : esperada.campos()) {
            String valor = valorDe(registro, campo.nome());

            if (valor == null || valor.isBlank()) {
                if (campo.obrigatorio() && amostra.temCampo(campo.nome())) {
                    reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                            RegraDeValidacao.VALOR_OBRIGATORIO_VAZIO, campo.nome(), null,
                            "O campo \"" + campo.nome() + "\" e obrigatorio e chegou vazio.",
                            null, registro));
                }
                continue;
            }

            if (campo.tamanhoMaximo() != null && valor.length() > campo.tamanhoMaximo()) {
                reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                        RegraDeValidacao.TAMANHO_EXCEDIDO, campo.nome(), recortar(valor),
                        "O campo \"" + campo.nome() + "\" tem " + valor.length()
                        + " caracteres e o limite e " + campo.tamanhoMaximo() + ".",
                        null, registro));
            }

            if (campo.formato() != null && !Numeros.FORMATO_BRASILEIRO.equals(campo.formato())
                    && campo.formato().startsWith("^")
                    && !valor.matches(campo.formato())) {
                reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                        RegraDeValidacao.FORMATO_INVALIDO, campo.nome(), recortar(valor),
                        "O valor \"" + recortar(valor) + "\" nao tem o formato que o campo \""
                        + campo.nome() + "\" exige.", null, registro));
            }

            if (campo.temDominio()) {
                boolean conhecido = campo.dominio().stream()
                        .anyMatch(aceito -> LeitorDeEsquema.mesmoValor(aceito, valor));
                if (!conhecido) {
                    reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                            RegraDeValidacao.FORA_DO_DOMINIO, campo.nome(), recortar(valor),
                            "O valor \"" + recortar(valor) + "\" nao esta entre os conhecidos do campo \""
                            + campo.nome() + "\": " + String.join(", ", campo.dominio()) + ".",
                            null, registro));
                }
            }

            conferirNumero(amostra, campo, valor, linha, registro, reprovacoes);
        }
    }

    private void conferirNumero(Amostra amostra, CampoEsperado campo, String valor,
                                int linha, Map<String, String> registro,
                                List<Reprovacao> reprovacoes) {

        boolean numerico = switch (campo.tipo()) {
            case NUMERO, NUMERO_EM_TEXTO -> true;
            default -> false;
        };
        if (!numerico) {
            return;
        }

        var leitura = amostra.numeroNativo(campo.nome(), linha)
                ? Numeros.lerNativo(valor) : Numeros.ler(valor, campo.formato());

        if (leitura.valor() == null) {
            reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                    RegraDeValidacao.TIPO_INESPERADO, campo.nome(), recortar(valor),
                    "O campo \"" + campo.nome() + "\" deveria ser numero e veio \""
                    + recortar(valor) + "\".", null, registro));
            return;
        }

        if (leitura.ambiguo()) {
            reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                    RegraDeValidacao.NUMERO_AMBIGUO, campo.nome(), recortar(valor),
                    leitura.observacao(), null, registro));
        }

        if (campo.temFaixa()) {
            double numero = leitura.valor();
            boolean abaixo = campo.minimo() != null && numero < campo.minimo();
            boolean acima = campo.maximo() != null && numero > campo.maximo();

            if (abaixo || acima) {
                reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                        RegraDeValidacao.FORA_DA_FAIXA, campo.nome(), recortar(valor),
                        "O campo \"" + campo.nome() + "\" vale " + numero
                        + " e a faixa aceita vai de "
                        + (campo.minimo() == null ? "qualquer valor" : campo.minimo())
                        + " a " + (campo.maximo() == null ? "qualquer valor" : campo.maximo()) + ".",
                        null, registro));
            }
        }
    }

    // O diferencial da quarentena: nao so recusa a coordenada, diz o que
    // parece ter acontecido. Os 1.288 registros do IBAMA fora do Brasil
    // tem latitude e longitude trocadas, ou o sinal perdido -- e isso se
    // descobre testando as hipoteses, nao olhando o numero.
    //
    // Nenhuma hipotese CORRIGE o dado. Corrigir em silencio seria
    // inventar dado; quem corrige e o dono da fonte.
    private void conferirCoordenada(Amostra amostra, CamadaEsperada esperada,
                                    EsquemaDoTipo esquema, Map<String, String> registro,
                                    int linha, List<Reprovacao> reprovacoes) {

        var nomeLon = esperada.campoDeLongitude();
        var nomeLat = esperada.campoDeLatitude();
        if (nomeLon.isEmpty() || nomeLat.isEmpty() || esquema.limites() == null) {
            return;
        }

        Double lon = Numeros.simples(valorDe(registro, nomeLon.get())).orElse(null);
        Double lat = Numeros.simples(valorDe(registro, nomeLat.get())).orElse(null);
        if (lon == null || lat == null) {
            return;
        }

        var limites = esquema.limites();
        if (limites.contem(lon, lat)) {
            return;
        }

        String valor = "lon=" + lon + " lat=" + lat;

        if (lon == 0 || lat == 0) {
            reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                    RegraDeValidacao.SEM_GEORREFERENCIA, nomeLon.get(), valor,
                    "O registro nao tem georreferencia: " + (lon == 0 && lat == 0
                            ? "longitude e latitude vieram zeradas."
                            : (lon == 0 ? "a longitude veio zerada." : "a latitude veio zerada.")),
                    null, registro));
            return;
        }

        String diagnostico = null;
        if (limites.contem(lat, lon)) {
            diagnostico = "Latitude e longitude parecem trocadas: nos campos invertidos, "
                    + "o ponto cai dentro do Brasil.";
        } else if (limites.contem(lon, -lat)) {
            diagnostico = "A latitude esta positiva no hemisferio sul; o sinal parece ter sido perdido.";
        } else if (limites.contem(-lon, lat)) {
            diagnostico = "A longitude esta positiva; o sinal parece ter sido perdido.";
        } else if (limites.contem(-lat, -lon)) {
            diagnostico = "Latitude e longitude parecem trocadas E com o sinal perdido.";
        }

        reprovacoes.add(new Reprovacao(amostra.camada(), linha,
                RegraDeValidacao.COORDENADA_FORA, nomeLon.get(), valor,
                "A coordenada cai fora do territorio brasileiro.", diagnostico, registro));
    }

    private static Optional<Amostra> achar(List<Amostra> amostras, CamadaEsperada esperada) {
        return amostras.stream().filter(a -> esperada.reconhece(a.camada())).findFirst();
    }

    // O nome do campo no arquivo pode diferir de caixa do nome no
    // esquema. Reprovar por caixa seria reprovar dado correto.
    private static String nomeReal(Amostra amostra, String nome) {
        return amostra.campos().stream()
                .filter(c -> c.equalsIgnoreCase(nome))
                .findFirst().orElse(nome);
    }

    private static String valorDe(Map<String, String> registro, String nome) {
        if (registro == null || nome == null) {
            return null;
        }
        String direto = registro.get(nome);
        if (direto != null) {
            return direto;
        }
        return registro.entrySet().stream()
                .filter(par -> par.getKey().equalsIgnoreCase(nome))
                .map(Map.Entry::getValue)
                .findFirst().orElse(null);
    }

    private static String recortar(String valor) {
        if (valor == null) {
            return null;
        }
        return valor.length() <= 200 ? valor : valor.substring(0, 197) + "...";
    }
}
