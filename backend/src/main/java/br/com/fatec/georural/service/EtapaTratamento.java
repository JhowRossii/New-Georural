package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.esquema.EsquemaDoTipo;
import br.com.fatec.georural.dto.response.RodadaResponse;
import br.com.fatec.georural.entity.Etapa;
import br.com.fatec.georural.entity.SituacaoEtapa;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.service.leitura.ColetorDeFeicoes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

// A etapa TRATAMENTO, no contrato da M2.2. US#32 e US#09.
//
// Nao e @Transactional, pelo mesmo motivo da VALIDACAO: baixar e
// converter um shapefile estadual leva minutos. Cada feicao e gravada
// na sua propria chamada ao PKG_TRATAMENTO, e o resumo so entra no fim.
@Service
public class EtapaTratamento {

    private static final Logger log = LoggerFactory.getLogger(EtapaTratamento.class);

    private static final int TETO_DE_FEICOES = 200_000;

    private final Rodadas rodadas;
    private final LeitorDeEsquema leitorDeEsquema;
    private final ColetorDeFeicoes coletor;
    private final br.com.fatec.georural.service.leitura.ColetorDeAmostras amostras;
    private final Validacao validacao;
    private final ArmazenamentoDeObjetos armazenamento;
    private final Geometrias geometrias;
    private final RegistroDoTratamento registro;
    private final ObjectMapper json;
    private final String limitePadrao;

    public EtapaTratamento(Rodadas rodadas, LeitorDeEsquema leitorDeEsquema,
                           ColetorDeFeicoes coletor,
                           br.com.fatec.georural.service.leitura.ColetorDeAmostras amostras, Validacao validacao,
                           ArmazenamentoDeObjetos armazenamento, Geometrias geometrias,
                           RegistroDoTratamento registro, ObjectMapper json,
                           @Value("${georural.tratamento.limite:PR}") String limitePadrao) {
        this.rodadas = rodadas;
        this.leitorDeEsquema = leitorDeEsquema;
        this.coletor = coletor;
        this.amostras = amostras;
        this.validacao = validacao;
        this.armazenamento = armazenamento;
        this.geometrias = geometrias;
        this.registro = registro;
        this.json = json;
        this.limitePadrao = limitePadrao;
    }

    public RodadaResponse executar(String rodada, Long usuarioId) {
        var dados = rodadas.dadosDaEtapa(rodada);
        var etapa = rodadas.iniciar(rodada, Etapa.TRATAMENTO);

        // Reexecutar limpa o que a tentativa anterior gravou. Sem isso a
        // zona tratada dobraria a cada reexecucao -- e a US#09 promete
        // "um dado unico", nao um dado duplicado a cada tentativa.
        EsquemaDoTipo esquema = leitorDeEsquema
                .ler(dados.tipoCodigo(), dados.tipoEsquema()).orElse(null);

        ColetorDeFeicoes.Coleta coleta;
        try (InputStream conteudo = armazenamento.abrir(Zona.BRUTA, dados.chaveObjeto())) {
            coleta = coletor.coletar(conteudo, dados.nomeOriginal(), TETO_DE_FEICOES, esquema);
        } catch (Exception falha) {
            log.error("Falha ao ler o arquivo {} para tratar: {}",
                    dados.arquivoId(), falha.toString(), falha);
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    "Nao foi possivel ler o arquivo guardado para tratar: " + falha.getMessage(),
                    Map.of("tratado", false));
            return rodadas.estado(rodada);
        }

        // Reconfere a mesma fonte bruta e cruza camada, linha e atributos antes de gravar.
        try (InputStream conteudo = armazenamento.abrir(Zona.BRUTA, dados.chaveObjeto())) {
            var leitura = amostras.coletar(conteudo, dados.nomeOriginal(), TETO_DE_FEICOES);
            var resultado = validacao.conferir(leitura.amostras(), esquema);
            if (!Validacao.apto(resultado, leitura.amostras(), esquema, leitura.ressalva()))
                throw new IllegalStateException("Validacao nao permite tratamento seletivo.");
            record Chave(String camada, int linha) {}
            var rejeitadas = new java.util.HashSet<Chave>();
            resultado.reprovacoes().forEach(r -> rejeitadas.add(new Chave(r.camada(), r.linha())));
            var aprovadas = new java.util.HashMap<Chave, Map<String, String>>();
            for (var amostra : leitura.amostras()) {
                if (esquema.camada(amostra.camada()).isEmpty()) continue;
                for (int i = 0; i < amostra.registros().size(); i++) {
                    var chave = new Chave(amostra.camada(), i + 1);
                    if (!rejeitadas.contains(chave)) aprovadas.put(chave, amostra.registros().get(i));
                }
            }
            var selecionadas = new ArrayList<ColetorDeFeicoes.Feicao>();
            for (var feicao : coleta.feicoes()) {
                var chave = new Chave(feicao.camada(), feicao.linha());
                if (rejeitadas.contains(chave)) continue;
                var atributos = aprovadas.remove(chave);
                if (atributos == null || !atributos.equals(feicao.atributos()))
                    throw new IllegalStateException("Feicao sem correspondencia exata na validacao: " + chave);
                selecionadas.add(feicao);
            }
            if (!aprovadas.isEmpty() || selecionadas.size() != resultado.aprovados())
                throw new IllegalStateException("Nem todas as feicoes aprovadas foram encontradas.");
            coleta = new ColetorDeFeicoes.Coleta(selecionadas, coleta.camadas(), true, null);
        } catch (Exception falha) {
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    "Selecao segura bloqueada: " + falha.getMessage(), Map.of("tratado", false));
            return rodadas.estado(rodada);
        }

        if (coleta.feicoes().isEmpty()) {
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    "Nenhuma feicao com geometria saiu deste arquivo."
                    + (coleta.ressalva() == null
                        ? " O tratamento le shapefile, GeoJSON e CSV com coordenada em coluna."
                        : " " + coleta.ressalva()),
                    Map.of("tratado", false));
            return rodadas.estado(rodada);
        }

        int apagadas = geometrias.apagarDaExecucao(dados.execucaoId());
        if (apagadas > 0) {
            log.info("Tratamento da rodada {} refeito: {} feicoes antigas descartadas.",
                    rodada, apagadas);
        }

        geometrias.registrar(dados.execucaoId(), "LEITURA", null,
                coleta.feicoes().size(), coleta.feicoes().size(),
                "Lidas " + coleta.feicoes().size() + " feicoes de "
                + coleta.camadas().size() + " camada(s) do arquivo " + dados.nomeOriginal() + ".");

        String limite = geometrias.limite(limitePadrao).isPresent() ? limitePadrao : null;
        var desfechos = new EnumMap<Desfecho, Integer>(Desfecho.class);
        var camadas = new LinkedHashSet<String>();

        for (var feicao : coleta.feicoes()) {
            Desfecho desfecho = gravar(dados, feicao, limite);
            desfechos.merge(desfecho, 1, Integer::sum);
            if (desfecho == Desfecho.GRAVADA || desfecho == Desfecho.RECORTADA) {
                camadas.add(feicao.camada());
            }
        }

        int gravadas = desfechos.getOrDefault(Desfecho.GRAVADA, 0)
                + desfechos.getOrDefault(Desfecho.RECORTADA, 0);

        if (gravadas == 0) {
            rodadas.concluir(etapa.getId(), SituacaoEtapa.FALHOU,
                    "Nenhuma feicao chegou a zona tratada. " + porDesfecho(desfechos),
                    Map.of("tratado", false, "porDesfecho", nomes(desfechos)));
            return rodadas.estado(rodada);
        }

        if (limite != null) {
            geometrias.registrar(dados.execucaoId(), "RECORTE", null,
                    coleta.feicoes().size(), gravadas,
                    "Recortado pelo limite " + limite + ". "
                    + desfechos.getOrDefault(Desfecho.FORA_DO_LIMITE, 0)
                    + " feicao(oes) caiu(ram) inteiramente fora.");
        }

        for (String camada : camadas) {
            geometrias.dissolver(dados.execucaoId(), camada);
        }

        registro.chegouNaTratada(dados.arquivoId(), usuarioId, gravadas, camadas.size());

        boolean limpo = desfechos.getOrDefault(Desfecho.GEOMETRIA_INVALIDA, 0) == 0
                && desfechos.getOrDefault(Desfecho.SEM_GEOMETRIA, 0) == 0
                && desfechos.getOrDefault(Desfecho.FORA_DO_LIMITE, 0) == 0
                && desfechos.getOrDefault(Desfecho.ERRO, 0) == 0
                && coleta.completa();

        rodadas.concluir(etapa.getId(),
                limpo ? SituacaoEtapa.CONCLUIDA : SituacaoEtapa.COM_RESSALVA,
                gravadas + " feicao(oes) em " + camadas.size()
                + " camada(s) na zona tratada. " + porDesfecho(desfechos),
                retrato(dados, coleta, camadas, gravadas, desfechos, limite));

        return rodadas.estado(rodada);
    }

    private enum Desfecho {
        GRAVADA, RECORTADA, FORA_DO_LIMITE, GEOMETRIA_INVALIDA, SEM_GEOMETRIA, ERRO
    }

    private Desfecho gravar(Rodadas.DadosDaEtapa dados, ColetorDeFeicoes.Feicao feicao,
                            String limite) {
        try {
            String resposta = geometrias.gravarFeicao(
                    dados.execucaoId(), dados.arquivoId(), dados.conjuntoId(),
                    feicao.camada(), feicao.identificador(), feicao.wkt(),
                    atributos(feicao), areaDeclarada(feicao), limite);
            return Desfecho.valueOf(resposta);
        } catch (IllegalArgumentException desconhecido) {
            log.error("O PKG_TRATAMENTO devolveu um desfecho que o Java nao conhece.", desconhecido);
            return Desfecho.ERRO;
        } catch (RuntimeException falha) {
            log.error("Falha ao gravar a feicao {} da camada {}: {}",
                    feicao.identificador(), feicao.camada(), falha.toString());
            return Desfecho.ERRO;
        }
    }

    // US#32, padronizacao: o nome do atributo desce para minusculas e o
    // valor perde o espaco das pontas. A fonte entrega "AREA_KM2" e
    // " 207.013 " e isso nao pode virar duas chaves diferentes depois.
    private String atributos(ColetorDeFeicoes.Feicao feicao) {
        if (feicao.atributos() == null || feicao.atributos().isEmpty()) {
            return null;
        }
        var limpo = new LinkedHashMap<String, String>();
        feicao.atributos().forEach((nome, valor) -> limpo.put(
                nome.trim().toLowerCase(java.util.Locale.ROOT),
                valor == null ? null : valor.trim()));
        return json.writeValueAsString(limpo);
    }

    // A area que a FONTE declara. Guardada para comparar, nunca para
    // usar: no CAR de Coronel Domingos Soares ela diverge 0,25% da
    // geometria do proprio arquivo.
    private static Double areaDeclarada(ColetorDeFeicoes.Feicao feicao) {
        for (var par : feicao.atributos().entrySet()) {
            String nome = par.getKey().toLowerCase(java.util.Locale.ROOT);
            if (nome.equals("area") || nome.equals("area_ha") || nome.equals("ha_total")
                    || nome.equals("area_km2") || nome.equals("qtd_area_e")) {
                try {
                    double valor = Double.parseDouble(par.getValue().trim().replace(',', '.'));
                    return nome.equals("area_km2") ? valor * 100 : valor;
                } catch (RuntimeException naoEhNumero) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String porDesfecho(Map<Desfecho, Integer> desfechos) {
        var partes = new ArrayList<String>();
        desfechos.forEach((d, q) -> {
            if (d != Desfecho.GRAVADA && d != Desfecho.RECORTADA) {
                partes.add(q + " " + d.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
            }
        });
        if (desfechos.containsKey(Desfecho.RECORTADA)) {
            partes.add(desfechos.get(Desfecho.RECORTADA) + " recortada(s) pelo limite");
        }
        return partes.isEmpty() ? "Nenhuma feicao descartada." : String.join("; ", partes) + ".";
    }

    private static Map<String, Integer> nomes(Map<Desfecho, Integer> desfechos) {
        var fora = new LinkedHashMap<String, Integer>();
        desfechos.forEach((d, q) -> fora.put(d.name(), q));
        return fora;
    }

    private Map<String, Object> retrato(Rodadas.DadosDaEtapa dados, ColetorDeFeicoes.Coleta coleta,
                                        java.util.Set<String> camadas, int gravadas,
                                        Map<Desfecho, Integer> desfechos, String limite) {
        var retrato = new LinkedHashMap<String, Object>();
        retrato.put("tratado", true);
        retrato.put("arquivo", dados.nomeOriginal());
        retrato.put("lidas", coleta.feicoes().size());
        retrato.put("gravadas", gravadas);
        retrato.put("camadas", List.copyOf(camadas));
        retrato.put("limite", limite == null ? "nenhum limite cadastrado" : limite);
        retrato.put("porDesfecho", nomes(desfechos));
        retrato.put("completa", coleta.completa());
        if (coleta.ressalva() != null) {
            retrato.put("ressalva", coleta.ressalva());
        }
        retrato.put("camadasTratadas", geometrias.camadas(dados.execucaoId()));
        return retrato;
    }
}