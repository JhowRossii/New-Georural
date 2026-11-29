package br.com.fatec.georural.config;

// O interceptador sabe quem chamou, por qual rota e com que resultado.
// So o servico sabe QUAL registro foi afetado e como ele estava antes.
// Este contexto e onde o servico deposita esse detalhe, sem precisar
// montar nem gravar registro de auditoria nenhum.
//
// ThreadLocal porque vive dentro de uma requisicao. O interceptador
// limpa ao final, sempre: o Tomcat reaproveita a thread, e detalhe
// vazado iria parar na auditoria da proxima requisicao.
public final class ContextoDeAuditoria {

    private static final ThreadLocal<Detalhe> ATUAL = new ThreadLocal<>();

    private ContextoDeAuditoria() {
    }

    public static final class Detalhe {
        private Long registroId;
        private Object antes;
        private Object depois;

        public Long registroId() {
            return registroId;
        }

        public Object antes() {
            return antes;
        }

        public Object depois() {
            return depois;
        }
    }

    private static Detalhe detalhe() {
        Detalhe detalhe = ATUAL.get();
        if (detalhe == null) {
            detalhe = new Detalhe();
            ATUAL.set(detalhe);
        }
        return detalhe;
    }

    public static void registro(Long id) {
        detalhe().registroId = id;
    }

    public static void antes(Object estado) {
        detalhe().antes = estado;
    }

    public static void depois(Object estado) {
        detalhe().depois = estado;
    }

    public static Detalhe capturar() {
        return ATUAL.get();
    }

    public static void limpar() {
        ATUAL.remove();
    }
}
