package br.com.fatec.georural.service;

import br.com.fatec.georural.dto.response.RecursosResponse;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;

// US#30. JVM e disco vem do proprio processo; o acervo vem do banco.
@Service
public class RecursosDaPlataforma {

    private final EntityManager em;

    public RecursosDaPlataforma(EntityManager em) {
        this.em = em;
    }

    @Transactional(readOnly = true)
    public RecursosResponse medir() {
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        File raiz = new File(".");

        long total = raiz.getTotalSpace();
        long livre = raiz.getUsableSpace();
        double usoDisco = total <= 0 ? 0 : (total - livre) * 100.0 / total;

        // JPQL usa o nome da entidade, nao o da tabela: nao depende de
        // nenhum nome de coluna.
        long arquivos = em.createQuery("select count(a) from ArquivoBruto a", Long.class).getSingleResult();
        long membros = em.createQuery("select count(i) from ItemDoPacote i", Long.class).getSingleResult();

        Number bytes = (Number) em.createNativeQuery(
                "SELECT NVL(SUM(arq_tamanho_bytes), 0) FROM ARQUIVO_BRUTO").getSingleResult();

        return new RecursosResponse(
                new RecursosResponse.Processador(arredondar(usoProcessoPct())),
                new RecursosResponse.Memoria(heap.getUsed(), Math.max(heap.getMax(), 0)),
                new RecursosResponse.Disco(arredondar(usoDisco)),
                new RecursosResponse.Acervo(bytes.longValue(), arquivos, membros));
    }

    // getProcessCpuLoad so existe na implementacao da Sun/Oracle. Em
    // outra JVM devolve -1 em vez de quebrar a tela inteira.
    private static double usoProcessoPct() {
        var os = ManagementFactory.getOperatingSystemMXBean();

        if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
            double carga = sun.getProcessCpuLoad();
            return carga < 0 ? 0 : carga * 100;
        }

        return 0;
    }

    private static double arredondar(double valor) {
        return Math.round(valor * 100) / 100.0;
    }
}