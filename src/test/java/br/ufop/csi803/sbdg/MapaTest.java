package br.ufop.csi803.sbdg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.ufop.csi803.sbdg.servico.ConsultaService;
import br.ufop.csi803.sbdg.servico.EscolaService;
import br.ufop.csi803.sbdg.servico.MapaService;
import br.ufop.csi803.sbdg.web.ErroNegocio;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Camadas do mapa interativo sobre os dados sintéticos (V1000): filtros, deslocamento,
 * generalização cartográfica e recorte pela área visível (Base, seções 5.3, 11.1, 11.2 e 14.5).
 */
@Transactional
class MapaTest extends TesteIntegracao {

    @Autowired
    MapaService mapa;

    @Autowired
    ConsultaService consultas;

    @Autowired
    EscolaService escolas;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void filtrosDasEscolas() {
        assertEquals(List.of(31000001L, 31000004L), codigos(mapa.escolas(null, "3", null, null, null), "cod_inep"));
        assertEquals(List.of(31000002L, 31000003L), codigos(mapa.escolas(null, null, null, "rural", null), "cod_inep"));
        assertEquals(List.of(31000003L, 31000004L), codigos(mapa.escolas("3136207", null, null, null, null), "cod_inep"));
        assertEquals(4, features(mapa.escolas(null, null, null, null, null)).size());
    }

    @Test
    void buscaPorNomeIgnoraAcentosENaoTemCuringas() {
        jdbc.update("""
                INSERT INTO escola (cod_inep, nome, cod_ibge, cod_dependencia, cod_situacao, localizacao, endereco, geom)
                VALUES (31000006, 'ESCOLA SÃO JOSÉ', 3131703, 3, 1, 'urbana', 'Rua', ST_GeomFromText('POINT(-43.26 -19.66)', 4674))""");
        for (String busca : List.of("são josé", "SAO JOSE", "Sao José")) {
            assertEquals(List.of(31000006L), codigos(mapa.escolas(null, null, null, null, busca), "cod_inep"), busca);
            assertEquals(List.of(31000006L),
                    escolas.listar(busca, null, PageRequest.of(0, 10)).map(e -> e.codInep()).getContent(), busca);
        }
        // % e _ são texto comum, e não curingas do LIKE
        for (String busca : List.of("_", "%", "e_ rural")) {
            assertTrue(features(mapa.escolas(null, null, null, null, busca)).isEmpty(), busca);
            assertEquals(0, escolas.listar(busca, null, PageRequest.of(0, 10)).getTotalElements(), busca);
        }
        assertEquals(List.of(31000002L), codigos(mapa.escolas(null, null, null, null, "e2 RURAL"), "cod_inep"));
    }

    @Test
    void deslocamentoMarcaOGrupoSemMudarAGeometria() {
        jdbc.update("""
                INSERT INTO escola (cod_inep, nome, cod_ibge, cod_dependencia, cod_situacao, localizacao, endereco, geom)
                SELECT 31000005, 'MESMO PONTO', cod_ibge, 3, 1, 'urbana', 'Rua', geom FROM escola WHERE cod_inep = 31000001""");
        Map<Long, JsonNode> escolas = features(mapa.escolas(null, null, null, null, null)).stream()
                .collect(Collectors.toMap(f -> f.get("properties").get("cod_inep").asLong(), f -> f));

        JsonNode a = escolas.get(31000001L);
        JsonNode b = escolas.get(31000005L);
        assertEquals(2, a.get("properties").get("coincidentes").asInt());
        assertEquals(1, a.get("properties").get("ordem_no_ponto").asInt());
        assertEquals(2, b.get("properties").get("ordem_no_ponto").asInt());
        assertEquals(1, escolas.get(31000002L).get("properties").get("coincidentes").asInt());
        // O deslocamento é só desenho: as duas saem com a coordenada real
        assertEquals(a.get("geometry"), b.get("geometry"));
    }

    @Test
    void generalizacaoSimplificaSemPerderTrechos() {
        // Trecho com 51 vértices em ziguezague de ~0,5 m dentro de Itabira
        StringBuilder wkt = new StringBuilder("MULTILINESTRING((");
        for (int i = 0; i <= 50; i++) {
            wkt.append(i == 0 ? "" : ", ").append(-43.29 + i * 0.0016).append(' ').append(-19.64 + (i % 2) * 0.000005);
        }
        wkt.append("))");
        Long id = jdbc.queryForObject("""
                INSERT INTO trecho_rodoviario (id_trecho, codigo, cod_ibge, cod_jurisdicao, cod_superficie, extensao_km, geom)
                VALUES (3, 'MG-999', 3131703, 'E', 'LEN', 1, ST_GeomFromText(?, 4674)) RETURNING id_trecho""", Long.class, wkt.toString());

        JsonNode longe = mapa.trechos(null, null, null, "9", null);
        JsonNode perto = mapa.trechos(null, null, null, "15", null);
        assertEquals(3, features(longe).size());
        assertEquals(3, features(perto).size());
        assertTrue(longe.get("generalizacao").get("tolerancia_m").asDouble() > 100);
        assertEquals(0, perto.get("generalizacao").get("tolerancia_m").asDouble());
        assertEquals(2, vertices(trecho(longe, id)));
        assertEquals(51, vertices(trecho(perto, id)));
        assertEquals(51, trecho(longe, id).get("properties").get("vertices").asInt());
    }

    @Test
    void recorteDaAreaVisivelEFiltros() {
        // Envelope só sobre João Monlevade: a BR-381 (Itabira) fica de fora
        assertEquals(List.of(2L), codigos(mapa.trechos(null, null, null, "13", "-43.19,-19.7,-43.1,-19.6"), "id_trecho"));
        assertEquals(List.of(2L), codigos(mapa.trechos("IMP", null, null, null, null), "id_trecho"));
        assertEquals(List.of(1L), codigos(mapa.trechos(null, null, "BR-381", null, null), "id_trecho"));
    }

    @Test
    void municipiosTrazemOsIndicadores() {
        List<JsonNode> municipios = features(mapa.municipios());
        assertEquals(2, municipios.size());
        municipios.forEach(m -> assertEquals(2, m.get("properties").get("escolas").asInt()));
    }

    @Test
    void rodoviaPavimentadaMaisProximaIgualAForcaBruta() {
        // E4 fica a ~110 m da MG-129, mas ela é só implantada; a pavimentada é a BR-381
        List<JsonNode> partes = features(mapa.rodoviaMaisProxima("31000004"));
        assertEquals(2, partes.size());
        JsonNode ligacao = partes.get(1).get("properties");
        assertEquals("ligacao", ligacao.get("tipo").asString());
        assertEquals("BR-381", ligacao.get("rodovia").asString());
        int esperado = jdbc.queryForObject("""
                SELECT round(min(ST_Distance(e.geom::geography, t.geom::geography)))::int
                FROM escola e, trecho_rodoviario t
                WHERE e.cod_inep = 31000004 AND t.cod_superficie IN ('PAV', 'DUP', 'EOD')""", Integer.class);
        assertEquals(esperado, ligacao.get("distancia_m").asInt());
    }

    @Test
    void raioIgualAForcaBruta() {
        for (String raio : List.of("1", "5", "50")) {
            List<Long> esperado = jdbc.queryForList("""
                    SELECT cod_inep FROM escola
                    WHERE ST_Distance(geom::geography, ST_SetSRID(ST_MakePoint(-43.25, -19.65), 4674)::geography) <= ? * 1000
                    ORDER BY cod_inep""", Long.class, Double.parseDouble(raio));
            var r = consultas.raio("-43.25", "-19.65", raio, null);
            assertEquals(esperado, codigos(r.resultado(), "cod_inep").stream().sorted().toList(), "raio " + raio);
        }
        assertEquals(List.of(31000001L), codigos(consultas.raio("-43.25", "-19.65", "1", null).resultado(), "cod_inep"));
    }

    @Test
    void parametrosInvalidosApontamOCampo() {
        assertEquals("localizacao", campo(() -> mapa.escolas(null, null, null, "x", null)));
        assertEquals("situacao", campo(() -> mapa.escolas(null, null, "9", null, null)));
        assertEquals("area", campo(() -> mapa.trechos(null, null, null, null, "1,2")));
        assertEquals("zoom", campo(() -> mapa.trechos(null, null, null, "30", null)));
        assertEquals("codInep", campo(() -> mapa.rodoviaMaisProxima("31999999")));
        assertEquals("raio", campo(() -> consultas.raio("-43.2", "-19.6", "0", null)));
    }

    private static String campo(Runnable chamada) {
        return assertThrows(ErroNegocio.class, chamada::run).getErros().keySet().iterator().next();
    }

    private static List<JsonNode> features(JsonNode colecao) {
        return StreamSupport.stream(colecao.get("features").spliterator(), false).toList();
    }

    private static List<Long> codigos(JsonNode colecao, String chave) {
        return features(colecao).stream().map(f -> f.get("properties").get(chave).asLong()).toList();
    }

    private static JsonNode trecho(JsonNode colecao, Long id) {
        return features(colecao).stream().filter(f -> f.get("properties").get("id_trecho").asLong() == id).findFirst().orElseThrow();
    }

    private static int vertices(JsonNode trecho) {
        int n = 0;
        for (JsonNode linha : trecho.get("geometry").get("coordinates")) {
            n += linha.size();
        }
        return n;
    }
}
