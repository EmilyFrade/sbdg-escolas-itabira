package br.ufop.csi803.sbdg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.ufop.csi803.sbdg.servico.ConsultaService;
import br.ufop.csi803.sbdg.web.ConsultaResultado;
import br.ufop.csi803.sbdg.web.ErroNegocio;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Consultas espaciais sobre os dados sintéticos (V1000). Os valores esperados vêm
 * da geometria montada à mão ou de um cálculo por força bruta, sem índice.
 * Base de Conhecimento, seções 9, 14.3, 14.4 e 14.5.
 */
class ConsultaTest extends TesteIntegracao {

    @Autowired
    ConsultaService consultas;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void distanciaComDWithinAchaSoAEscolaPertoDaRodovia() {
        // E1 está a ~550 m da BR-381; E2, a ~4,4 km
        assertEquals(List.of(31000001L), codigos(consultas.distanciaRodovia("BR-381", null, "1"), "cod_inep"));
    }

    @Test
    void distanciaDaRodoviaMaisProximaIgualAForcaBruta() {
        ConsultaResultado r = consultas.distanciaRodovia(null, null, "50");
        assertEquals(4, features(r).size());
        for (JsonNode f : features(r)) {
            long inep = f.get("properties").get("cod_inep").asLong();
            int esperado = jdbc.queryForObject("""
                    SELECT round(min(ST_Distance(e.geom::geography, t.geom::geography)))::int
                    FROM escola e, trecho_rodoviario t WHERE e.cod_inep = ?""", Integer.class, inep);
            assertEquals(esperado, f.get("properties").get("distancia_m").asInt(), "escola " + inep);
        }
    }

    @Test
    void vizinhoMaisProximoVemEmOrdemDeDistancia() {
        ConsultaResultado r = consultas.proximas("-43.25", "-19.65", "2", null);
        assertEquals(List.of(31000001L, 31000002L), codigos(r, "cod_inep"));
        List<Long> distancias = codigos(r, "distancia_m");
        assertTrue(distancias.get(0) <= distancias.get(1));
    }

    @Test
    void isoladasUsaSoRodoviaPavimentada() {
        // E4 fica a ~110 m da MG-129, mas ela é só implantada (IMP); a pavimentada mais perto é a BR-381
        assertEquals(List.of(31000003L), codigos(consultas.isoladas("5", null), "cod_inep"));
        assertEquals(List.of(31000003L, 31000004L), codigos(consultas.isoladas("5", "false"), "cod_inep"));
    }

    @Test
    void contencaoPorMunicipio() {
        ConsultaResultado r = consultas.contencao("3131703", "within", null);
        assertEquals(List.of(31000001L, 31000002L), codigos(r, "cod_inep").stream().sorted().toList());
        assertEquals(2L, ((Number) r.resumo().get("ST_CoveredBy (todas)")).longValue());
    }

    @Test
    void rodoviaInteiraNumMunicipioInterceptaMasNaoCruza() {
        assertEquals(List.of(3131703L), codigos(consultas.intersecao("BR-381", "intersects"), "cod_ibge"));
        assertTrue(features(consultas.intersecao("BR-381", "crosses")).isEmpty());
    }

    @Test
    void agregacaoEUniaoDosMunicipios() {
        ConsultaResultado r = consultas.indicadores("3131703, 3136207,,3131703");
        assertEquals(4, ((Number) r.resumo().get("Escolas")).intValue());
        assertEquals(2, ((Number) r.resumo().get("Seleção: municípios")).intValue());
        // A união de dois vizinhos tem a área da soma (subdivisão planar)
        BigDecimal uniao = (BigDecimal) r.resumo().get("Seleção: área da união (km²)");
        BigDecimal soma = (BigDecimal) r.resumo().get("Área (km²)");
        assertTrue(uniao.subtract(soma).abs().compareTo(new BigDecimal("0.2")) <= 0, uniao + " x " + soma);
    }

    @Test
    void parametrosInvalidosApontamOCampo() {
        assertEquals("rurais", campo(() -> consultas.isoladas("5", "abc")));
        assertEquals("dependencia", campo(() -> consultas.proximas("-43.2", "-19.6", "3", "2.7")));
        assertEquals("dependencia", campo(() -> consultas.proximas("-43.2", "-19.6", "3", "9")));
        assertEquals("quantidade", campo(() -> consultas.proximas("-43.2", "-19.6", "2.5", null)));
        ErroNegocio erro = assertThrows(ErroNegocio.class, () -> consultas.proximas("", "-19.6", "3", null));
        assertEquals("Informe a longitude.", erro.getMessage());
    }

    private static String campo(Runnable consulta) {
        return assertThrows(ErroNegocio.class, consulta::run).getErros().keySet().iterator().next();
    }

    private static List<JsonNode> features(ConsultaResultado r) {
        return StreamSupport.stream(r.resultado().get("features").spliterator(), false).toList();
    }

    private static List<Long> codigos(ConsultaResultado r, String chave) {
        return features(r).stream().map(f -> f.get("properties").get(chave).asLong()).toList();
    }
}
