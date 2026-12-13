package br.ufop.csi803.sbdg.servico;

import static br.ufop.csi803.sbdg.servico.SqlEspacial.PAVIMENTADAS;
import static br.ufop.csi803.sbdg.servico.SqlEspacial.inteiro;
import static br.ufop.csi803.sbdg.servico.SqlEspacial.numero;
import static br.ufop.csi803.sbdg.servico.SqlEspacial.vazio;

import br.ufop.csi803.sbdg.web.ErroNegocio;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Camadas do mapa interativo (Integrante 5), em GeoJSON (Base, seções 14.5 e 15.6).
 *
 * <p>A representação fica como está no banco; o que muda aqui é a apresentação (seção 5.3):
 * <ul>
 *   <li>trechos: generalização cartográfica por simplificação, com a tolerância escolhida
 *       pelo zoom, e recorte pela área visível com {@code &&}, que usa o índice GiST
 *       (seções 11.1 e 14.5);</li>
 *   <li>escolas: as que dividem a mesma coordenada recebem o número do grupo, para a tela
 *       aplicar o deslocamento (seção 11.2) sem alterar a geometria guardada.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MapaService {

    /** Acima deste zoom do Leaflet, os trechos vêm com todos os vértices. */
    static final int ZOOM_SEM_GENERALIZACAO = 15;

    /** Metros por pixel no zoom 0 (Web Mercator), já multiplicado por cos(19,7°), a latitude da região. */
    private static final double METROS_POR_PIXEL_Z0 = 156_543.03 * Math.cos(Math.toRadians(19.7));

    private final NamedParameterJdbcTemplate jdbc;
    private final SqlEspacial espacial;

    public JsonNode escolas(String municipio, String dependencia, String situacao, String localizacao, String nome) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        StringBuilder filtro = new StringBuilder();
        if (vazio(municipio) != null) {
            p.addValue("municipio", espacial.exigirMunicipio(municipio, "municipio"));
            filtro.append("\n  AND e.cod_ibge = :municipio");
        }
        if (vazio(dependencia) != null) {
            p.addValue("dependencia", espacial.exigirDependencia(dependencia));
            filtro.append("\n  AND e.cod_dependencia = :dependencia");
        }
        if (vazio(situacao) != null) {
            p.addValue("situacao", espacial.exigirSituacao(situacao));
            filtro.append("\n  AND e.cod_situacao = :situacao");
        }
        if (vazio(localizacao) != null) {
            String valor = localizacao.trim().toLowerCase(Locale.ROOT);
            if (!valor.equals("urbana") && !valor.equals("rural")) {
                throw ErroNegocio.campo("localizacao", "Escolha urbana ou rural.");
            }
            p.addValue("localizacao", valor);
            filtro.append("\n  AND e.localizacao = :localizacao");
        }
        if (vazio(nome) != null) {
            // Mesma busca do cadastro: sem acentos, sem diferença de maiúsculas, curingas escapados
            p.addValue("nome", Textos.paraBusca(nome));
            filtro.append("\n  AND translate(lower(e.nome), 'áàâãéêíóôõúüç', 'aaaaeeiooouuc') LIKE '%' || :nome || '%' ESCAPE '\\'");
        }
        return espacial.colecao("""
                SELECT e.cod_inep, e.nome, e.cod_ibge, m.nome AS municipio,
                       e.cod_dependencia, d.descricao AS dependencia,
                       e.cod_situacao, s.descricao AS situacao,
                       e.localizacao, e.endereco, e.bairro, e.cep,
                       -- Conflito visual: quantas escolas dividem este ponto e a posição desta no grupo
                       count(*) OVER (PARTITION BY e.geom) AS coincidentes,
                       row_number() OVER (PARTITION BY e.geom ORDER BY e.cod_inep) AS ordem_no_ponto,
                       e.geom
                FROM escola e
                JOIN municipio m ON m.cod_ibge = e.cod_ibge
                JOIN dominio_dependencia d ON d.cod_dependencia = e.cod_dependencia
                JOIN dominio_situacao s ON s.cod_situacao = e.cod_situacao
                WHERE true%s
                ORDER BY e.cod_inep""".formatted(filtro), p);
    }

    public JsonNode trechos(String superficie, String jurisdicao, String rodovia, String zoom, String area) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        StringBuilder filtro = new StringBuilder();
        if (vazio(superficie) != null) {
            espacial.exigirSuperficie(superficie);
            p.addValue("superficie", superficie);
            filtro.append("\n  AND t.cod_superficie = :superficie");
        }
        if (vazio(jurisdicao) != null) {
            espacial.exigirJurisdicao(jurisdicao);
            p.addValue("jurisdicao", jurisdicao);
            filtro.append("\n  AND t.cod_jurisdicao = :jurisdicao");
        }
        if (vazio(rodovia) != null) {
            espacial.exigirRodovia(rodovia, "rodovia");
            p.addValue("rodovia", rodovia);
            filtro.append("\n  AND t.codigo = :rodovia");
        }
        if (vazio(area) != null) {
            String[] partes = area.split(",");
            if (partes.length != 4) {
                throw ErroNegocio.campo("area", "Informe a área como oeste,sul,leste,norte.");
            }
            p.addValue("oeste", numero(partes[0], "area", -180, 180, "a longitude oeste"))
                    .addValue("sul", numero(partes[1], "area", -90, 90, "a latitude sul"))
                    .addValue("leste", numero(partes[2], "area", -180, 180, "a longitude leste"))
                    .addValue("norte", numero(partes[3], "area", -90, 90, "a latitude norte"));
            // && compara os retângulos envolventes e usa o índice GiST idx_trecho_geom
            filtro.append("\n  AND t.geom && ST_MakeEnvelope(:oeste, :sul, :leste, :norte, 4674)");
        }
        int z = vazio(zoom) == null ? ZOOM_SEM_GENERALIZACAO : inteiro(zoom, "zoom", 0, 22, "o zoom");
        double tolerancia = toleranciaMetros(z);
        p.addValue("tolerancia", tolerancia);

        // Generalização cartográfica (seção 11.1): simplificação em UTM 23S, em metros,
        // preservando a topologia de cada trecho; a extensão continua a do banco.
        ObjectNode colecao = (ObjectNode) espacial.colecao("""
                SELECT t.id_trecho, coalesce(nullif(t.codigo, ''), 'sem código') AS codigo,
                       t.cod_jurisdicao, j.descricao AS jurisdicao,
                       t.cod_superficie, s.descricao AS superficie,
                       t.extensao_km, m.nome AS municipio,
                       ST_NPoints(t.geom) AS vertices,
                       CASE WHEN :tolerancia = 0 THEN t.geom
                            -- ST_Multi: a simplificação devolve LineString quando sobra uma parte só
                            ELSE ST_Multi(ST_Transform(ST_SimplifyPreserveTopology(ST_Transform(t.geom, 31983), :tolerancia), 4674))
                       END AS geom
                FROM trecho_rodoviario t
                JOIN municipio m ON m.cod_ibge = t.cod_ibge
                JOIN dominio_jurisdicao j ON j.cod_jurisdicao = t.cod_jurisdicao
                JOIN dominio_superficie s ON s.cod_superficie = t.cod_superficie
                WHERE true%s
                ORDER BY t.id_trecho""".formatted(filtro), p);

        long originais = 0;
        long exibidos = 0;
        for (JsonNode f : colecao.get("features")) {
            originais += f.get("properties").get("vertices").asLong();
            for (JsonNode linha : f.get("geometry").get("coordinates")) {
                exibidos += linha.size();
            }
        }
        // Membro extra do FeatureCollection (permitido pela RFC 7946) com o efeito da generalização
        colecao.putObject("generalizacao")
                .put("zoom", z)
                .put("tolerancia_m", tolerancia)
                .put("vertices_originais", originais)
                .put("vertices_exibidos", exibidos);
        return colecao;
    }

    /**
     * Rodovia pavimentada mais próxima de uma escola: o trecho (k-NN com {@code <->}, desempate
     * pela distância exata) e a menor ligação entre os dois (ST_ShortestLine), para o detalhe.
     */
    public JsonNode rodoviaMaisProxima(String codInep) {
        long cod = inteiro(codInep, "codInep", 10_000_000, 99_999_999, "o código INEP");
        MapSqlParameterSource p = new MapSqlParameterSource("cod", cod);
        espacial.exigir("SELECT EXISTS (SELECT 1 FROM escola WHERE cod_inep = :cod)", p, "codInep",
                "Esta escola não está cadastrada.");
        return espacial.colecao("""
                WITH perto AS (
                    SELECT t.id_trecho, coalesce(nullif(t.codigo, ''), 'sem código') AS rodovia,
                           s.descricao AS superficie,
                           round(ST_Distance(e.geom::geography, t.geom::geography))::int AS distancia_m,
                           t.geom AS trecho, ST_ShortestLine(e.geom, t.geom) AS ligacao
                    FROM escola e
                    CROSS JOIN LATERAL (
                        SELECT * FROM trecho_rodoviario t
                        WHERE t.cod_superficie IN %s
                        ORDER BY e.geom::geography <-> t.geom::geography
                        LIMIT 3
                    ) t
                    JOIN dominio_superficie s ON s.cod_superficie = t.cod_superficie
                    WHERE e.cod_inep = :cod
                    ORDER BY distancia_m
                    LIMIT 1
                )
                SELECT 'trecho' AS tipo, rodovia, superficie, distancia_m, trecho AS geom FROM perto
                UNION ALL
                SELECT 'ligacao', rodovia, superficie, distancia_m, ligacao FROM perto""".formatted(PAVIMENTADAS), p);
    }

    public JsonNode municipios() {
        return espacial.colecao("""
                SELECT cod_ibge, nome AS municipio, populacao, area_km2, escolas, em_atividade, rurais,
                       federais, estaduais, municipais, privadas, escolas_100km2, escolas_10mil_hab,
                       km_rodovia, km_pavimentada, geom
                FROM vw_indicadores_municipio   -- agregação por área da V5
                ORDER BY nome""", new MapSqlParameterSource());
    }

    /** Meio pixel no zoom pedido, em metros; zero (sem simplificar) a partir do zoom 15. */
    static double toleranciaMetros(int zoom) {
        if (zoom >= ZOOM_SEM_GENERALIZACAO) {
            return 0;
        }
        return Math.round(METROS_POR_PIXEL_Z0 / Math.pow(2, zoom) / 2 * 10) / 10.0;
    }
}
