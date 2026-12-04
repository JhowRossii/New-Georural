package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.request.UsuarioEdicaoRequest;
import br.com.fatec.georural.dto.request.UsuarioRequest;
import br.com.fatec.georural.dto.response.Pagina;
import br.com.fatec.georural.dto.response.UsuarioResponse;
import br.com.fatec.georural.entity.Perfil;
import br.com.fatec.georural.entity.Usuario;
import br.com.fatec.georural.exception.RegistroNaoEncontradoException;
import br.com.fatec.georural.exception.RegraDeNegocioException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// US#31. A consulta e montada com o EntityManager, e nao com metodos
// novos no UsuarioRepository: a entidade ja tem tudo que a tela pede, e
// assim nenhum arquivo existente muda de contrato.
@Service
public class GestaoDeUsuarios {

    private final EntityManager em;
    private final KeycloakAdmin keycloak;

    public GestaoDeUsuarios(EntityManager em, KeycloakAdmin keycloak) {
        this.em = em;
        this.keycloak = keycloak;
    }

    @Transactional(readOnly = true)
    public Pagina<UsuarioResponse> listar(String busca, Long perfilId, String status,
                                          int pagina, int tamanho) {

        if (pagina < 0 || tamanho < 1 || tamanho > 100) {
            throw new RegraDeNegocioException("A paginacao pedida e invalida.");
        }

        if (status != null && !status.isBlank() && !List.of("S", "N").contains(status)) {
            throw new RegraDeNegocioException("O status deve ser S ou N.");
        }

        StringBuilder onde = new StringBuilder(" where 1 = 1");

        if (busca != null && !busca.isBlank()) {
            onde.append(" and (lower(u.nome) like :termo or lower(u.email) like :termo)");
        }
        if (perfilId != null) {
            onde.append(" and u.perfil.id = :perfilId");
        }
        if (status != null && !status.isBlank()) {
            onde.append(" and u.status = :status");
        }

        TypedQuery<Usuario> consulta = em.createQuery(
                "select u from Usuario u" + onde + " order by u.nome asc", Usuario.class);

        TypedQuery<Long> total = em.createQuery(
                "select count(u) from Usuario u" + onde, Long.class);

        aplicar(consulta, busca, perfilId, status);
        aplicar(total, busca, perfilId, status);

        List<UsuarioResponse> itens = consulta
                .setFirstResult(pagina * tamanho)
                .setMaxResults(tamanho)
                .getResultList()
                .stream()
                .map(GestaoDeUsuarios::converter)
                .toList();

        long quantos = total.getSingleResult();
        int totalPaginas = (int) Math.ceil(quantos / (double) tamanho);

        return new Pagina<>(itens, pagina, tamanho, quantos, totalPaginas,
                pagina == 0, pagina >= totalPaginas - 1);
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponse.PerfilResponse> perfis() {
        return em.createQuery("select p from Perfil p order by p.nome", Perfil.class)
                .getResultList()
                .stream()
                .map(p -> new UsuarioResponse.PerfilResponse(
                        p.getId(), p.getFuncao(), p.getNome(), p.getDescricao()))
                .toList();
    }

    @Transactional(readOnly = true)
    public UsuarioResponse detalhar(Long id) {
        return converter(exigir(id));
    }

    @Transactional
    public UsuarioResponse criar(UsuarioRequest pedido) {
        String email = pedido.email().trim().toLowerCase();

        Long repetidos = em.createQuery(
                        "select count(u) from Usuario u where lower(u.email) = :email", Long.class)
                .setParameter("email", email)
                .getSingleResult();

        if (repetidos > 0) {
            throw new RegraDeNegocioException("Ja existe um usuario com o e-mail " + email + ".");
        }

        Perfil perfil = perfil(pedido.perfilId());

        // Keycloak primeiro: se ele recusar, nenhuma linha fica no banco.
        String keycloakId = keycloak.criar(pedido.nome().trim(), email);

        Usuario usuario = new Usuario(perfil, keycloakId, pedido.nome().trim(), email);
        em.persist(usuario);
        em.flush();

        return new UsuarioResponse(usuario.getId(), usuario.getNome(), usuario.getEmail(),
                perfil.getId(), perfil.getNome(), perfil.getFuncao(), usuario.getStatus(),
                usuario.getUltimoLogin(), true);
    }

    @Transactional
    public UsuarioResponse editar(Long id, UsuarioEdicaoRequest pedido) {
        if (pedido.vazio()) {
            throw new RegraDeNegocioException("Nenhuma alteracao foi informada.");
        }

        Usuario usuario = exigir(id);

        if (pedido.nome() != null && !pedido.nome().isBlank()) {
            usuario.alterarNome(pedido.nome().trim());
        }
        if (pedido.perfilId() != null) {
            usuario.alterarPerfil(perfil(pedido.perfilId()));
        }

        em.flush();
        return converter(usuario);
    }

    @Transactional
    public UsuarioResponse definirAtivo(Long id, boolean ativo) {
        Usuario usuario = exigir(id);

        if (usuario.ativo() == ativo) {
            throw new RegraDeNegocioException(
                    "O usuario ja esta " + (ativo ? "ativo" : "desativado") + ".");
        }

        // No Keycloak primeiro: desativar so no banco deixaria a conta
        // entrando no portal e sendo barrada depois, com 403 solto.
        keycloak.definirHabilitado(usuario.getKeycloakId(), ativo);
        usuario.definirAtivo(ativo);

        em.flush();
        return converter(usuario);
    }

    @Transactional(readOnly = true)
    public UsuarioResponse reenviarConvite(Long id) {
        Usuario usuario = exigir(id);

        if (!usuario.ativo()) {
            throw new RegraDeNegocioException(
                    "O convite so pode ser reenviado para uma conta ativa.");
        }

        keycloak.reenviarConvite(usuario.getKeycloakId());

        UsuarioResponse base = converter(usuario);

        return new UsuarioResponse(base.id(), base.nome(), base.email(), base.perfilId(),
                base.perfilNome(), base.perfilFuncao(), base.status(), base.ultimoLogin(), true);
    }

    // Conta que existe num lado e nao no outro. No projeto anterior foi
    // exatamente a tela de usuarios que travou num erro de client do
    // Keycloak -- aqui a divergencia aparece em vez de virar 500.
    @Transactional(readOnly = true)
    public List<UsuarioResponse.DivergenciaResponse> divergencias() {
        Set<String> noRealm = keycloak.identificadores();

        List<UsuarioResponse.DivergenciaResponse> achados = new ArrayList<>();

        for (Usuario u : em.createQuery("select u from Usuario u", Usuario.class).getResultList()) {
            if (!noRealm.contains(u.getKeycloakId())) {
                achados.add(new UsuarioResponse.DivergenciaResponse(u.getId(), u.getEmail(),
                        "SEM_CONTA_NO_KEYCLOAK",
                        "A linha existe em USUARIO mas nao ha conta com este identificador no realm."));
            }
        }

        return achados;
    }

    // Os dois parametros vao para as duas consultas. Em laco sobre
    // List.of(a, b) o Java tem que inferir um tipo comum entre
    // TypedQuery<Usuario> e TypedQuery<Long>, e isso e frageis a toa.
    private static void aplicar(jakarta.persistence.Query q, String busca,
                                Long perfilId, String status) {
        if (busca != null && !busca.isBlank()) {
            q.setParameter("termo", "%" + busca.trim().toLowerCase() + "%");
        }
        if (perfilId != null) {
            q.setParameter("perfilId", perfilId);
        }
        if (status != null && !status.isBlank()) {
            q.setParameter("status", status);
        }
    }

    private Usuario exigir(Long id) {
        Usuario usuario = em.find(Usuario.class, id);

        if (usuario == null) {
            throw new RegistroNaoEncontradoException("O usuario", id);
        }

        return usuario;
    }

    private Perfil perfil(Long id) {
        Perfil perfil = em.find(Perfil.class, id);

        if (perfil == null) {
            throw new RegistroNaoEncontradoException("O perfil", id);
        }

        return perfil;
    }

    private static UsuarioResponse converter(Usuario u) {
        Perfil p = u.getPerfil();

        return new UsuarioResponse(u.getId(), u.getNome(), u.getEmail(),
                p.getId(), p.getNome(), p.getFuncao(), u.getStatus(), u.getUltimoLogin(), null);
    }
}