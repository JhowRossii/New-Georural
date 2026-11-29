package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.request.RegraRequest;
import br.com.fatec.georural.entity.ParametroRegra;
import br.com.fatec.georural.entity.RegraCalculo;
import br.com.fatec.georural.entity.SituacaoRegra;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import br.com.fatec.georural.repository.RegraCalculoRepository;
import br.com.fatec.georural.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;

// US#14: cadastrar regras e parametros e manter o historico.
//
// Nao existe "editar regra". Mudanca cria versao nova, em rascunho, e a
// promocao troca a vigente. O historico sao as versoes, e por isso a
// pergunta "qual regra valia quando este numero foi calculado?" sempre
// tem resposta.
@Service
public class Regras {

    private static final Set<String> INDICADORES =
            Set.of("IAE", "IRL", "ICV", "IAPP", "ISAP", "IDESMAT", "IFC");

    private final RegraCalculoRepository regras;
    private final UsuarioRepository usuarios;

    public Regras(RegraCalculoRepository regras, UsuarioRepository usuarios) {
        this.regras = regras;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true)
    public List<RegraCalculo> listar() {
        var todas = regras.findAllByOrderByIndicadorAscVersaoDesc();
        todas.forEach(r -> r.getParametros().size());
        return todas;
    }

    @Transactional(readOnly = true)
    public List<RegraCalculo> doIndicador(String indicador) {
        String codigo = normalizar(indicador);
        var lista = regras.findByIndicadorOrderByVersaoDesc(codigo);
        if (lista.isEmpty()) {
            throw new RegistroNaoEncontradoException(
                    "A regra do indicador", codigo);
        }
        lista.forEach(r -> r.getParametros().size());
        return lista;
    }

    @Transactional(readOnly = true)
    public RegraCalculo vigente(String indicador) {
        String codigo = normalizar(indicador);
        var regra = regras.findByIndicadorAndSituacao(codigo, SituacaoRegra.VIGENTE)
                .orElseThrow(() -> new RegistroNaoEncontradoException(
                        "A regra vigente do indicador", codigo));
        regra.getParametros().size();
        return regra;
    }

    @Transactional
    public RegraCalculo criar(RegraRequest pedido, Long usuarioId) {
        String codigo = normalizar(pedido.indicador());
        if (!INDICADORES.contains(codigo)) {
            throw new RegraDeNegocioException("O indicador " + codigo
                    + " nao existe. Os indicadores sao: " + String.join(", ", INDICADORES) + ".");
        }

        int proxima = regras.findTopByIndicadorOrderByVersaoDesc(codigo)
                .map(r -> r.getVersao() + 1).orElse(1);

        var regra = new RegraCalculo(codigo, proxima, pedido.descricao().trim(),
                pedido.vigenteDe(), usuarios.getReferenceById(usuarioId));

        if (pedido.parametros() != null) {
            for (var p : pedido.parametros()) {
                regra.getParametros().add(new ParametroRegra(regra, p.chave().trim(),
                        p.valor().trim(), p.unidade(), p.descricao().trim()));
            }
        }
        return regras.save(regra);
    }

    // A troca tem ordem obrigatoria: a vigente antiga vira SUBSTITUIDA
    // ANTES de a nova virar VIGENTE. O indice unico sobre expressao do
    // banco so admite uma vigente por indicador, e ele e conferido a
    // cada comando -- inverter a ordem da erro de chave duplicada.
    @Transactional
    public RegraCalculo promover(Long id) {
        var nova = regras.findById(id).orElseThrow(() ->
                new RegistroNaoEncontradoException("A regra", id));

        if (!nova.emRascunho()) {
            throw new RegraDeNegocioException("A regra " + nova.getIndicador() + " v"
                    + nova.getVersao() + " nao esta em rascunho: a situacao dela e "
                    + nova.getSituacao() + ".");
        }

        regras.findByIndicadorAndSituacao(nova.getIndicador(), SituacaoRegra.VIGENTE)
                .ifPresent(antiga -> {
                    antiga.substituir();
                    regras.saveAndFlush(antiga);
                });

        nova.promover();
        var promovida = regras.saveAndFlush(nova);
        promovida.getParametros().size();
        return promovida;
    }

    private static String normalizar(String indicador) {
        return indicador == null ? "" : indicador.trim().toUpperCase(Locale.ROOT);
    }
}