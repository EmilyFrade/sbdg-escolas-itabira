package br.ufop.csi803.sbdg.servico;

import br.ufop.csi803.sbdg.web.ConsultaResultado;
import br.ufop.csi803.sbdg.web.ConsultaResultado.Coluna;
import br.ufop.csi803.sbdg.web.ErroNegocio;
import br.ufop.csi803.sbdg.web.Rodovia;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consultas e análises espaciais (Integrante 4): distância, contenção, interseção e
 * agregação por área, seguindo a Base de Conhecimento, seções 9, 14.3, 14.4 e 14.5.
 *
 * <p>As medidas em metros usam o cast para GEOGRAPHY (seção 14.3), atendido pelos
 * índices de expressão da V5. No vizinho mais próximo (k-NN), o operador {@code <->} entre
 * GEOGRAPHY mede na esfera e o ST_Distance mede no esferoide; por isso o índice traz alguns
 * candidatos e a distância exata decide entre eles (diferenças de poucos metros em empates).
 * Cada consulta devolve o resultado em GeoJSON, montado
 * pelo próprio PostGIS (seção 14.5), e o texto do SQL executado.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConsultaService {

    /** Superfícies com pavimento (V3): pavimentada, duplicada e em obras de duplicação. */
    private static final String PAVIMENTADAS = "('PAV', 'DUP', 'EOD')";

    private static final int MAXIMO_MUNICIPIOS = 100;

    private static final String PONTO = "ST_SetSRID(ST_MakePoint(:lon, :lat), 4674)";

    private static final Map<String, String> PREDICADOS_CONTENCAO = Map.of(
            "coveredby", "ST_CoveredBy(e.geom, m.geom)",
            "within", "ST_Within(e.geom, m.geom)",
            "contains", "ST_Contains(m.geom, e.geom)");

    private static final Map<String, String> PREDICADOS_INTERSECAO = Map.of(
            "intersects", "ST_Intersects(m.geom, r.geom)",
            "crosses", "ST_Crosses(m.geom, r.geom)",
            "touches", "ST_Touches(m.geom, r.geom)");

    private static final String ESCOLA_COLUNAS = """
            e.cod_inep, e.nome, m.nome AS municipio, d.descricao AS dependencia, e.localizacao""";

    private static final String ESCOLA_JUNCOES = """
            FROM escola e
            JOIN municipio m ON m.cod_ibge = e.cod_ibge
            JOIN dominio_dependencia d ON d.cod_dependencia = e.cod_dependencia""";

    private static final List<Coluna> COLUNAS_ESCOLA = List.of(
            new Coluna("cod_inep", "INEP"),
            new Coluna("nome", "Escola"),
            new Coluna("municipio", "Município"),
            new Coluna("dependencia", "Dependência"),
            new Coluna("localizacao", "Localização"));

    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper json;

    public List<Rodovia> rodovias() {
        return jdbc.query("""
                SELECT codigo, count(*)::int AS trechos, round(sum(extensao_km), 1) AS km,
                       string_agg(DISTINCT cod_superficie, ', ') AS superficies
                FROM trecho_rodoviario
                WHERE nullif(codigo, '') IS NOT NULL
                GROUP BY codigo
                ORDER BY codigo""", new DataClassRowMapper<>(Rodovia.class));
    }

    // -------------------------------------------------------------------------
    // 1. Distância: escolas a até X km de uma rodovia (ST_DWithin, seção 14.5)
    // -------------------------------------------------------------------------
    public ConsultaResultado distanciaRodovia(String rodovia, String superficie, String raio) {
        double raioKm = numero(raio, "raio", 0.05, 50, "o raio");
        MapSqlParameterSource p = new MapSqlParameterSource("raio_m", raioKm * 1000);
        StringBuilder filtro = new StringBuilder();
        if (vazio(rodovia) == null) {
            rodovia = null;
        } else {
            exigirRodovia(rodovia, "rodovia");
            filtro.append("\n          AND r.codigo = :rodovia");
            p.addValue("rodovia", rodovia);
        }
        if (vazio(superficie) == null) {
            superficie = null;
        } else {
            exigir("SELECT EXISTS (SELECT 1 FROM dominio_superficie WHERE cod_superficie = :superficie)",
                    p.addValue("superficie", superficie), "superficie", "Esta superfície não existe.");
            filtro.append("\n          AND r.cod_superficie = :superficie");
        }

        String sql = """
                SELECT %s,
                       t.rodovia, t.superficie, round(t.distancia_m)::int AS distancia_m, e.geom
                %s
                CROSS JOIN LATERAL (
                    -- a rodovia mais próxima entre as que estão dentro do raio
                    SELECT c.rodovia, s.descricao AS superficie, c.distancia_m
                    FROM (
                        -- k-NN: 3 candidatos em ordem de distância pelo índice GiST
                        SELECT coalesce(nullif(r.codigo, ''), 'sem código') AS rodovia, r.cod_superficie,
                               ST_Distance(e.geom::geography, r.geom::geography) AS distancia_m
                        FROM trecho_rodoviario r
                        WHERE ST_DWithin(r.geom::geography, e.geom::geography, :raio_m)%s
                        ORDER BY e.geom::geography <-> r.geom::geography
                        LIMIT 3
                    ) c
                    JOIN dominio_superficie s ON s.cod_superficie = c.cod_superficie
                    ORDER BY c.distancia_m   -- desempate pela distância exata
                    LIMIT 1
                ) t
                ORDER BY t.distancia_m""".formatted(ESCOLA_COLUNAS, ESCOLA_JUNCOES, filtro);

        String trechos = "FROM trecho_rodoviario r WHERE true" + filtro;
        // A faixa (buffer, operação do diagrama de transformação, seção 11) serve só para
        // o desenho: as linhas são simplificadas em UTM 23S antes, porque o buffer das
        // linhas originais (~89 mil vértices) levava cerca de 2 s. A seleção das escolas
        // continua exata, feita com ST_DWithin na consulta principal.
        JsonNode referencia = colecao("""
                SELECT 'faixa' AS tipo, 'Faixa de ' || :raio_m / 1000 || ' km' AS rotulo,
                       ST_Transform(ST_Buffer(ST_Union(ST_Simplify(ST_Transform(r.geom, 31983),
                           greatest(:raio_m / 20, 25))), :raio_m, 'quad_segs=4'), 4674) AS geom
                %s
                HAVING count(*) > 0
                UNION ALL
                SELECT 'trecho', coalesce(nullif(r.codigo, ''), 'sem código'), r.geom
                %s""".formatted(trechos, trechos), p);

        JsonNode resultado = colecao(sql, p);
        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("Escolas no raio", resultado.get("features").size());
        resumo.put("Raio (km)", raioKm);
        resumo.put("Rodovia", rodovia == null ? "todas" : rodovia);
        return new ConsultaResultado(
                "Escolas próximas de rodovias", "Distância: ST_DWithin com GEOGRAPHY (metros)",
                "Seções 14.3 e 14.5 (\"clientes num raio de 500 m\"); buffer da faixa: seção 11",
                colunas(COLUNAS_ESCOLA, "rodovia", "Rodovia mais próxima", "superficie", "Superfície",
                        "distancia_m", "Distância (m)"),
                resumo, resultado, referencia, sql, p.getValues());
    }

    // -------------------------------------------------------------------------
    // 2. Distância: as N escolas mais próximas de um ponto (k-NN <->, seção 14.5)
    // -------------------------------------------------------------------------
    public ConsultaResultado proximas(String lon, String lat, String quantidade, String dependencia) {
        double x = numero(lon, "lon", -180, 180, "a longitude");
        double y = numero(lat, "lat", -90, 90, "a latitude");
        int n = inteiro(quantidade, "quantidade", 1, 50, "a quantidade");
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("lon", x).addValue("lat", y).addValue("n", n);
        String filtro = "";
        if (vazio(dependencia) != null) {
            p.addValue("dependencia", exigirDependencia(dependencia));
            filtro = "\n    WHERE e.cod_dependencia = :dependencia";
        }

        String sql = """
                SELECT * FROM (
                    SELECT %s,
                           round(ST_Distance(e.geom::geography, %s::geography))::int AS distancia_m,
                           e.geom
                    %s%s
                    -- k-NN: o operador <-> percorre o índice GiST em ordem de distância
                    ORDER BY e.geom::geography <-> %s::geography
                    LIMIT :n + 5
                ) k
                ORDER BY distancia_m   -- desempate pela distância exata
                LIMIT :n""".formatted(ESCOLA_COLUNAS, PONTO, ESCOLA_JUNCOES.replace("\n", "\n    "), filtro, PONTO);

        JsonNode referencia = colecao("SELECT 'ponto' AS tipo, 'Ponto escolhido' AS rotulo, " + PONTO + " AS geom", p);
        JsonNode resultado = colecao(sql, p);
        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("Escolas", resultado.get("features").size());
        JsonNode ultima = resultado.get("features").isEmpty() ? null
                : resultado.get("features").get(resultado.get("features").size() - 1);
        resumo.put("Mais distante (m)", ultima == null ? "–" : ultima.get("properties").get("distancia_m").asInt());
        return new ConsultaResultado(
                "Escolas mais próximas de um ponto", "Distância: vizinho mais próximo (k-NN) com o operador <->",
                "Seção 14.5 (\"farmácia mais próxima\") e 14.3 (distância em metros com GEOGRAPHY)",
                colunas(COLUNAS_ESCOLA, "distancia_m", "Distância (m)"),
                resumo, resultado, referencia, sql, p.getValues());
    }

    // -------------------------------------------------------------------------
    // 3. Distância: escolas longe da rodovia pavimentada mais próxima
    // -------------------------------------------------------------------------
    public ConsultaResultado isoladas(String distancia, String rurais) {
        double km = numero(distancia, "distancia", 0, 50, "a distância");
        boolean somenteRurais = switch (vazio(rurais) == null ? "true" : rurais.trim().toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw ErroNegocio.campo("rurais", "Escolha só as rurais (true) ou todas (false).");
        };
        MapSqlParameterSource p = new MapSqlParameterSource("distancia_m", km * 1000);

        String sql = """
                SELECT %s,
                       r.rodovia, round(r.distancia_m)::int AS distancia_m, e.geom
                %s
                CROSS JOIN LATERAL (
                    -- rodovia pavimentada mais próxima, medida em metros
                    SELECT c.* FROM (
                        -- k-NN: 3 candidatos em ordem de distância pelo índice GiST
                        SELECT coalesce(nullif(t.codigo, ''), 'sem código') AS rodovia,
                               ST_Distance(e.geom::geography, t.geom::geography) AS distancia_m
                        FROM trecho_rodoviario t
                        WHERE t.cod_superficie IN %s
                        ORDER BY e.geom::geography <-> t.geom::geography
                        LIMIT 3
                    ) c
                    ORDER BY c.distancia_m   -- desempate pela distância exata
                    LIMIT 1
                ) r
                WHERE r.distancia_m > :distancia_m%s
                ORDER BY r.distancia_m DESC""".formatted(ESCOLA_COLUNAS, ESCOLA_JUNCOES, PAVIMENTADAS,
                somenteRurais ? "\n  AND e.localizacao = 'rural'" : "");

        JsonNode referencia = colecao("""
                SELECT 'trecho' AS tipo, coalesce(nullif(codigo, ''), 'sem código') AS rotulo, geom
                FROM trecho_rodoviario WHERE cod_superficie IN %s""".formatted(PAVIMENTADAS), p);
        JsonNode resultado = colecao(sql, p);
        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("Escolas isoladas", resultado.get("features").size());
        resumo.put("Distância mínima (km)", km);
        resumo.put("Localização", somenteRurais ? "só rurais" : "todas");
        return new ConsultaResultado(
                "Escolas longe de rodovia pavimentada", "Distância: k-NN entre ponto e linha + ST_Distance com GEOGRAPHY",
                "Seções 14.3 e 14.5",
                colunas(COLUNAS_ESCOLA, "rodovia", "Rodovia pavimentada mais próxima", "distancia_m", "Distância (m)"),
                resumo, resultado, referencia, sql, p.getValues());
    }

    // -------------------------------------------------------------------------
    // 4. Contenção: escolas dentro de um município (ponto-em-polígono, seção 9.3)
    // -------------------------------------------------------------------------
    public ConsultaResultado contencao(String municipio, String predicado, String dependencia) {
        String condicao = PREDICADOS_CONTENCAO.get(vazio(predicado) == null ? "coveredby" : predicado);
        if (condicao == null) {
            throw ErroNegocio.campo("predicado", "Escolha ST_CoveredBy, ST_Within ou ST_Contains.");
        }
        MapSqlParameterSource p = new MapSqlParameterSource("municipio", exigirMunicipio(municipio));
        String filtro = "";
        if (vazio(dependencia) != null) {
            p.addValue("dependencia", exigirDependencia(dependencia));
            filtro = "\n  AND e.cod_dependencia = :dependencia";
        }

        String sql = """
                SELECT e.cod_inep, e.nome, d.descricao AS dependencia, e.localizacao,
                       -- distância até o limite do município, em metros
                       round(ST_Distance(e.geom::geography, ST_Boundary(m.geom)::geography))::int AS distancia_limite_m,
                       e.geom
                FROM escola e
                JOIN municipio m ON %s
                JOIN dominio_dependencia d ON d.cod_dependencia = e.cod_dependencia
                WHERE m.cod_ibge = :municipio%s
                ORDER BY distancia_limite_m""".formatted(condicao, filtro);

        // Os três predicados lado a lado mostram a diferença do DE-9IM na fronteira
        Map<String, Object> contagens = jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE ST_CoveredBy(e.geom, m.geom)) AS coveredby,
                       count(*) FILTER (WHERE ST_Within(e.geom, m.geom))    AS within,
                       count(*) FILTER (WHERE e.cod_ibge = m.cod_ibge)      AS atributo
                FROM municipio m JOIN escola e ON e.geom && m.geom OR e.cod_ibge = m.cod_ibge
                WHERE m.cod_ibge = :municipio""", p);
        JsonNode referencia = colecao("""
                SELECT 'municipio' AS tipo, nome AS rotulo, geom FROM municipio WHERE cod_ibge = :municipio""", p);
        JsonNode resultado = colecao(sql, p);
        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("Escolas no resultado", resultado.get("features").size());
        resumo.put("ST_CoveredBy (todas)", contagens.get("coveredby"));
        resumo.put("ST_Within (todas)", contagens.get("within"));
        resumo.put("Pelo atributo cod_ibge", contagens.get("atributo"));
        return new ConsultaResultado(
                "Escolas contidas em um município", "Contenção: " + condicao.replace("e.geom", "escola").replace("m.geom", "município"),
                "Seções 9.3 (DE-9IM: Within × CoveredBy), 14.4 (junção espacial) e 14.5 (ponto-em-polígono)",
                colunas(List.of(COLUNAS_ESCOLA.get(0), COLUNAS_ESCOLA.get(1), COLUNAS_ESCOLA.get(3), COLUNAS_ESCOLA.get(4)),
                        "distancia_limite_m", "Distância ao limite (m)"),
                resumo, resultado, referencia, sql, p.getValues());
    }

    // -------------------------------------------------------------------------
    // 5. Interseção: municípios que uma rodovia intercepta, cruza ou toca (BR-040, seção 14.4)
    // -------------------------------------------------------------------------
    public ConsultaResultado intersecao(String rodovia, String predicado) {
        String nome = vazio(predicado) == null ? "intersects" : predicado;
        String condicao = PREDICADOS_INTERSECAO.get(nome);
        if (condicao == null) {
            throw ErroNegocio.campo("predicado", "Escolha ST_Intersects, ST_Crosses ou ST_Touches.");
        }
        if (vazio(rodovia) == null) {
            throw ErroNegocio.campo("rodovia", "Escolha uma rodovia.");
        }
        exigirRodovia(rodovia, "rodovia");
        MapSqlParameterSource p = new MapSqlParameterSource("rodovia", rodovia);
        String rodoviaUnida = "(SELECT ST_Union(geom) AS geom FROM trecho_rodoviario WHERE codigo = :rodovia) r";

        String sql = """
                SELECT m.cod_ibge, m.nome AS municipio,
                       ST_Relate(m.geom, r.geom) AS matriz_de9im,
                       round((ST_Length(ST_Intersection(m.geom, r.geom)::geography) / 1000)::numeric, 2) AS km_no_municipio,
                       m.geom
                FROM municipio m,
                     %s
                WHERE %s
                ORDER BY km_no_municipio DESC, m.nome""".formatted(rodoviaUnida, condicao);

        Map<String, Object> contagens = jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE ST_Intersects(m.geom, r.geom)) AS intersects,
                       count(*) FILTER (WHERE ST_Crosses(m.geom, r.geom))    AS crosses,
                       count(*) FILTER (WHERE ST_Touches(m.geom, r.geom))    AS touches
                FROM municipio m, %s""".formatted(rodoviaUnida), p);
        JsonNode referencia = colecao("""
                SELECT 'trecho' AS tipo, codigo AS rotulo, geom FROM trecho_rodoviario WHERE codigo = :rodovia""", p);
        JsonNode resultado = colecao(sql, p);
        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("Municípios no resultado", resultado.get("features").size());
        resumo.put("ST_Intersects", contagens.get("intersects"));
        resumo.put("ST_Crosses", contagens.get("crosses"));
        resumo.put("ST_Touches", contagens.get("touches"));
        return new ConsultaResultado(
                "Municípios atravessados por uma rodovia",
                "Interseção: " + condicao.replace("m.geom", "município").replace("r.geom", rodovia) + " e matriz ST_Relate",
                "Seção 14.4 (exemplo da BR-040) e 9.3 (DE-9IM)",
                List.of(new Coluna("municipio", "Município"), new Coluna("matriz_de9im", "Matriz DE-9IM"),
                        new Coluna("km_no_municipio", "Km da rodovia no município")),
                resumo, resultado, referencia, sql, p.getValues());
    }

    // -------------------------------------------------------------------------
    // 6. Agregação por área: indicadores por município e união (ST_Union) da seleção
    // -------------------------------------------------------------------------
    public ConsultaResultado indicadores(String municipios) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String sql = """
                SELECT cod_ibge, nome AS municipio, area_km2, escolas, rurais, estaduais, municipais, privadas,
                       escolas_100km2, escolas_10mil_hab, km_rodovia, km_pavimentada, geom
                FROM vw_indicadores_municipio   -- ver V5: COUNT/SUM com junção espacial
                ORDER BY nome""";
        JsonNode resultado = colecao(sql, p);

        List<Integer> selecao = new ArrayList<>();
        if (vazio(municipios) != null) {
            // Vírgulas sobrando e códigos repetidos são ignorados
            List<String> codigos = Arrays.stream(municipios.split(",")).map(String::trim)
                    .filter(c -> !c.isEmpty()).distinct().toList();
            if (codigos.size() > MAXIMO_MUNICIPIOS) {
                throw ErroNegocio.campo("municipio", "Selecione no máximo " + MAXIMO_MUNICIPIOS + " municípios.");
            }
            for (String codigo : codigos) {
                selecao.add(exigirMunicipio(codigo));
            }
        }
        Map<String, Object> resumo = new LinkedHashMap<>(jdbc.queryForMap("""
                SELECT sum(escolas) AS "Escolas", sum(area_km2) AS "Área (km²)",
                       round(sum(escolas) / (sum(area_km2) / 100), 2) AS "Escolas por 100 km²",
                       sum(km_rodovia) AS "Km de rodovia"
                FROM vw_indicadores_municipio""", p));
        JsonNode referencia = colecao("SELECT NULL::geometry AS geom WHERE false", p);
        if (!selecao.isEmpty()) {
            p.addValue("municipios", selecao);
            // Fusão (dissolve) dos municípios escolhidos, como no exemplo "Santo%" da seção 14.4
            referencia = colecao("""
                    SELECT 'uniao' AS tipo,
                           string_agg(nome, ', ' ORDER BY nome) AS rotulo,
                           count(*) AS municipios,
                           sum(escolas) AS escolas,
                           round((ST_Area(ST_Union(geom)::geography) / 1e6)::numeric, 1) AS area_km2,
                           round(sum(escolas) / (ST_Area(ST_Union(geom)::geography) / 1e8)::numeric, 2) AS escolas_100km2,
                           sum(km_rodovia) AS km_rodovia,
                           ST_Union(geom) AS geom
                    FROM vw_indicadores_municipio
                    WHERE cod_ibge IN (:municipios)""", p);
            JsonNode uniao = referencia.get("features").get(0).get("properties");
            resumo.put("Seleção: municípios", uniao.get("municipios").asInt());
            resumo.put("Seleção: escolas", uniao.get("escolas").asInt());
            resumo.put("Seleção: área da união (km²)", uniao.get("area_km2").decimalValue());
            resumo.put("Seleção: escolas por 100 km²", uniao.get("escolas_100km2").decimalValue());
        }
        return new ConsultaResultado(
                "Indicadores por município", "Agregação por área: COUNT/SUM com junção espacial e ST_Union da seleção",
                "Seções 14.4 (GROUP BY e ST_Union) e 14.5 (contagem por área)",
                List.of(new Coluna("municipio", "Município"), new Coluna("area_km2", "Área (km²)"),
                        new Coluna("escolas", "Escolas"), new Coluna("rurais", "Rurais"),
                        new Coluna("estaduais", "Estaduais"), new Coluna("municipais", "Municipais"),
                        new Coluna("privadas", "Privadas"), new Coluna("escolas_100km2", "Escolas / 100 km²"),
                        new Coluna("escolas_10mil_hab", "Escolas / 10 mil hab."),
                        new Coluna("km_rodovia", "Km de rodovia"), new Coluna("km_pavimentada", "Km pavimentados")),
                resumo, resultado, referencia, sql, p.getValues());
    }

    // -------------------------------------------------------------------------

    /** Envolve a consulta num FeatureCollection; as colunas, menos geom, viram propriedades. */
    private JsonNode colecao(String sql, MapSqlParameterSource p) {
        String texto = jdbc.queryForObject("""
                SELECT json_build_object('type', 'FeatureCollection', 'features', coalesce(json_agg(
                         json_build_object('type', 'Feature',
                           'geometry', ST_AsGeoJSON(q.geom, 7, 0)::json,
                           'properties', to_jsonb(q) - 'geom')), '[]'::json))::text
                FROM (
                """ + sql + "\n) q", p, String.class);
        return json.readTree(texto);
    }

    private static List<Coluna> colunas(List<Coluna> base, String... pares) {
        List<Coluna> lista = new ArrayList<>(base);
        for (int i = 0; i < pares.length; i += 2) {
            lista.add(new Coluna(pares[i], pares[i + 1]));
        }
        return lista;
    }

    /** Número entre mínimo e máximo; aceita vírgula decimal. O nome vem com artigo: "o raio". */
    private static double numero(String valor, String campo, double minimo, double maximo, String nome) {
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

    private static int inteiro(String valor, String campo, int minimo, int maximo, String nome) {
        double n = numero(valor, campo, minimo, maximo, nome);
        if (n != Math.rint(n)) {
            throw ErroNegocio.campo(campo, maiuscula(nome) + " deve ser um número inteiro.");
        }
        return (int) n;
    }

    private static String maiuscula(String texto) {
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    private static String formatar(double n) {
        return n == Math.rint(n) ? String.valueOf((long) n) : String.valueOf(n).replace('.', ',');
    }

    private static String vazio(String valor) {
        return valor == null || valor.isBlank() ? null : valor;
    }

    private void exigirRodovia(String rodovia, String campo) {
        exigir("SELECT EXISTS (SELECT 1 FROM trecho_rodoviario WHERE codigo = :rodovia)",
                new MapSqlParameterSource("rodovia", rodovia), campo, "Esta rodovia não existe na base.");
    }

    private int exigirMunicipio(String codigo) {
        int cod = inteiro(codigo, "municipio", 1000000, 5999999, "o código do município");
        exigir("SELECT EXISTS (SELECT 1 FROM municipio WHERE cod_ibge = :c)",
                new MapSqlParameterSource("c", cod), "municipio", "Este município não está cadastrado.");
        return cod;
    }

    private short exigirDependencia(String valor) {
        short cod = (short) inteiro(valor, "dependencia", 1, 99, "a dependência");
        exigir("SELECT EXISTS (SELECT 1 FROM dominio_dependencia WHERE cod_dependencia = :c)",
                new MapSqlParameterSource("c", cod), "dependencia", "Esta dependência administrativa não existe.");
        return cod;
    }

    private void exigir(String sql, MapSqlParameterSource p, String campo, String mensagem) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject(sql, p, Boolean.class))) {
            throw ErroNegocio.campo(campo, mensagem);
        }
    }
}
