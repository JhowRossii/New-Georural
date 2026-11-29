package br.com.fatec.georural.dto.esquema;

import java.util.List;
import java.util.Map;
import java.util.Optional;

// Uma camada do arquivo: uma camada de shapefile, uma colecao de
// GeoJSON, ou o proprio CSV.
public record CamadaEsperada(
        String nome,

        // Fragmentos que identificam a camada quando o nome do arquivo
        // nao e estavel. SICAR e IBAMA batizam o shapefile pelo que a
        // camada E -- Area_do_Imovel, adm_embargos_ibama_a -- e o nome
        // vale entre versoes. IBGE, MMA e INPE batizam pelo que o
        // extrato E -- PR_Municipios_2025, shp_cnuc_2024_10_pol,
        // focos_br_pr_ref_2024 -- e o nome muda a cada publicacao.
        // A camada e reconhecida quando TODOS os fragmentos aparecem.
        List<String> apelidos,

        boolean obrigatoria,
        List<String> geometrias,
        List<CampoEsperado> campos,

        // Os campos que NAO podem sair da zona bruta. Decisao D-US08.1:
        // o embargo do IBAMA traz cpf_cnpj_e e nome_embar em 82.789 dos
        // 92.222 registros, e a quarentena e uma TELA -- se o gravador
        // nao remover estes campos antes de persistir, o CPF aparece
        // para qualquer perfil autenticado.
        List<String> camposSensiveis,

        // Quais campos carregam a coordenada, quando o formato guarda
        // latitude e longitude em colunas em vez de na geometria. E o
        // que permite diagnosticar lat/lon trocadas.
        Map<String, String> camposDeCoordenada,

        String separador) {

    // O nome exato vale primeiro. Os apelidos existem porque metade
    // das fontes publica o nome com estado, ano e mes dentro dele.
    public boolean reconhece(String nomeDaCamada) {
        String achado = Nomes.normalizar(nomeDaCamada);
        if (achado.equals(Nomes.normalizar(nome))) {
            return true;
        }
        return apelidos != null && !apelidos.isEmpty() && apelidos.stream()
                .allMatch(pedaco -> achado.contains(Nomes.normalizar(pedaco)));
    }

    public Optional<CampoEsperado> campo(String nome) {
        if (campos == null) {
            return Optional.empty();
        }
        return campos.stream().filter(c -> c.nome().equalsIgnoreCase(nome)).findFirst();
    }

    public boolean sensivel(String nomeDoCampo) {
        return camposSensiveis != null && camposSensiveis.stream()
                .anyMatch(s -> s.equalsIgnoreCase(nomeDoCampo));
    }

    public Optional<String> campoDeLongitude() {
        return coordenada("longitude");
    }

    public Optional<String> campoDeLatitude() {
        return coordenada("latitude");
    }

    private Optional<String> coordenada(String qual) {
        return camposDeCoordenada == null
                ? Optional.empty()
                : Optional.ofNullable(camposDeCoordenada.get(qual));
    }
}