package br.ufop.csi803.sbdg.servico;

import br.ufop.csi803.sbdg.web.ErroNegocio;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Peças comuns às consultas (Integrante 4) e às camadas do mapa (Integrante 5): o
 * FeatureCollection montado pelo próprio PostGIS (Base, seção 14.5) e a validação dos
 * parâmetros, com a mensagem apontando o campo.
 */
@Component
@RequiredArgsConstructor
public class SqlEspacial {

    /**
     * Superfícies com pavimento (V3): pavimentada, duplicada e em obras de duplicação. A
     * view vw_indicadores_municipio (V5) usa a mesma lista no km pavimentado.
     */
    public static final String PAVIMENTADAS = "('PAV', 'DUP', 'EOD')";

    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper json;

    /** Envolve a consulta num FeatureCollection; as colunas, menos geom, viram propriedades. */
    public JsonNode colecao(String sql, MapSqlParameterSource p) {
        String texto = jdbc.queryForObject("""
                SELECT json_build_object('type', 'FeatureCollection', 'features', coalesce(json_agg(
                         json_build_object('type', 'Feature',
                           'geometry', ST_AsGeoJSON(q.geom, 7, 0)::json,
                           'properties', to_jsonb(q) - 'geom')), '[]'::json))::text
                FROM (
                """ + sql + "\n) q", p, String.class);
        return json.readTree(texto);
    }

    /** Número entre mínimo e máximo; aceita vírgula decimal. O nome vem com artigo: "o raio". */
    public static double numero(String valor, String campo, double minimo, double maximo, String nome) {
        if (vazio(valor) == null) {
            throw ErroNegocio.campo(campo, "Informe " + nome + ".");
        }
        double n;
        try {
            n = Double.parseDouble(valor.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw ErroNegocio.campo(campo, maiuscula(nome) + " deve ser um número.");
        }
        if (Double.isNaN(n) || n < minimo || n > maximo) {
            throw ErroNegocio.campo(campo, "%s deve estar entre %s e %s.".formatted(maiuscula(nome), formatar(minimo), formatar(maximo)));
        }
        return n;
    }

    public static int inteiro(String valor, String campo, int minimo, int maximo, String nome) {
        double n = numero(valor, campo, minimo, maximo, nome);
        if (n != Math.rint(n)) {
            throw ErroNegocio.campo(campo, maiuscula(nome) + " deve ser um número inteiro.");
        }
        return (int) n;
    }

    public static String vazio(String valor) {
        return valor == null || valor.isBlank() ? null : valor;
    }

    static String maiuscula(String texto) {
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    static String formatar(double n) {
        return n == Math.rint(n) ? String.valueOf((long) n) : String.valueOf(n).replace('.', ',');
    }

    public void exigirRodovia(String rodovia, String campo) {
        exigir("SELECT EXISTS (SELECT 1 FROM trecho_rodoviario WHERE codigo = :rodovia)",
                new MapSqlParameterSource("rodovia", rodovia), campo, "Esta rodovia não existe na base.");
    }

    public int exigirMunicipio(String codigo, String campo) {
        int cod = inteiro(codigo, campo, 1000000, 5999999, "o código do município");
        exigir("SELECT EXISTS (SELECT 1 FROM municipio WHERE cod_ibge = :c)",
                new MapSqlParameterSource("c", cod), campo, "Este município não está cadastrado.");
        return cod;
    }

    public short exigirDependencia(String valor) {
        short cod = (short) inteiro(valor, "dependencia", 1, 99, "a dependência");
        exigir("SELECT EXISTS (SELECT 1 FROM dominio_dependencia WHERE cod_dependencia = :c)",
                new MapSqlParameterSource("c", cod), "dependencia", "Esta dependência administrativa não existe.");
        return cod;
    }

    public short exigirSituacao(String valor) {
        short cod = (short) inteiro(valor, "situacao", 1, 99, "a situação");
        exigir("SELECT EXISTS (SELECT 1 FROM dominio_situacao WHERE cod_situacao = :c)",
                new MapSqlParameterSource("c", cod), "situacao", "Esta situação de funcionamento não existe.");
        return cod;
    }

    public void exigirSuperficie(String valor) {
        exigir("SELECT EXISTS (SELECT 1 FROM dominio_superficie WHERE cod_superficie = :c)",
                new MapSqlParameterSource("c", valor), "superficie", "Esta superfície não existe.");
    }

    public void exigirJurisdicao(String valor) {
        exigir("SELECT EXISTS (SELECT 1 FROM dominio_jurisdicao WHERE cod_jurisdicao = :c)",
                new MapSqlParameterSource("c", valor), "jurisdicao", "Esta jurisdição não existe.");
    }

    public void exigir(String sql, MapSqlParameterSource p, String campo, String mensagem) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject(sql, p, Boolean.class))) {
            throw ErroNegocio.campo(campo, mensagem);
        }
    }
}
