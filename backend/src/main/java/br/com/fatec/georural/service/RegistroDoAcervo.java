package br.com.fatec.georural.service;

import br.com.fatec.georural.entity.ArquivoBruto;
import br.com.fatec.georural.entity.MovimentacaoZona;
import br.com.fatec.georural.entity.Zona;
import br.com.fatec.georural.repository.ArquivoBrutoRepository;
import br.com.fatec.georural.repository.ConjuntoDadosRepository;
import br.com.fatec.georural.repository.MovimentacaoZonaRepository;
import br.com.fatec.georural.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// A parte transacional do recebimento, separada de proposito.
//
// A subida para o data lake leva minutos num pacote do CAR. Fazer isso
// dentro de @Transactional seguraria uma conexao do Oracle o tempo todo,
// e um lote de dez arquivos esgotaria o pool. Entao a transacao comeca
// aqui, depois que o objeto ja esta guardado, e dura o que duram dois
// inserts.
//
// Recebe ids, nao entidades: as referencias sao resolvidas DENTRO desta
// transacao. Proxy do Hibernate obtido numa sessao e usado em outra e
// origem de erro em tempo de execucao, e aqui a fronteira entre as duas
// sessoes e justamente o upload.
@Service
public class RegistroDoAcervo {

    private final ArquivoBrutoRepository arquivos;
    private final MovimentacaoZonaRepository movimentacoes;
    private final ConjuntoDadosRepository conjuntos;
    private final UsuarioRepository usuarios;

    public RegistroDoAcervo(ArquivoBrutoRepository arquivos,
                            MovimentacaoZonaRepository movimentacoes,
                            ConjuntoDadosRepository conjuntos,
                            UsuarioRepository usuarios) {
        this.arquivos = arquivos;
        this.movimentacoes = movimentacoes;
        this.conjuntos = conjuntos;
        this.usuarios = usuarios;
    }

    @Transactional
    public ArquivoBruto registrar(Long conjuntoId, Long usuarioId, String nomeOriginal,
                                  String hash, long tamanhoBytes, String tipoConteudo,
                                  String competencia, String chaveObjeto) {

        var conjunto = conjuntos.getReferenceById(conjuntoId);
        var responsavel = usuarios.getReferenceById(usuarioId);

        var arquivo = arquivos.save(new ArquivoBruto(conjunto, responsavel, nomeOriginal,
                hash, tamanhoBytes, tipoConteudo, competencia, chaveObjeto));

        // A passagem de zona e gravada no mesmo commit do arquivo. Evento
        // de trajetoria nao se reconstroi depois: ou nasce junto do fato,
        // ou nao existe.
        movimentacoes.save(new MovimentacaoZona(arquivo, responsavel, Zona.BRUTA,
                "Recebido e guardado na zona bruta."));

        return arquivo;
    }
}
