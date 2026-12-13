package br.ufop.csi803.sbdg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.ufop.csi803.sbdg.servico.CargaInicialService;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Carga inicial com os CSV reais de db/seed/dados/tratados num banco esvaziado. Todas as
 * restrições valem durante a carga (R4, RT, R9), então o teste também confere que os dados
 * reais as atendem. A transação do teste desfaz tudo no fim.
 */
@Transactional
class CargaInicialTest extends TesteIntegracao {

    static final Path PASTA = Path.of("db/seed/dados/tratados");

    @Autowired
    CargaInicialService carga;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void esvaziar() {
        jdbc.update("DELETE FROM escola");
        jdbc.update("DELETE FROM trecho_rodoviario");
        jdbc.update("DELETE FROM municipio");
    }

    @Test
    void bancoVazioRecebeOsDadosTratados() {
        assertEquals(Map.of("municipio", 18L, "escola", 624L, "trecho_rodoviario", 148L), carga.carregarSeVazio(PASTA));
        assertEquals(18, contar("municipio"));
        assertEquals(624, contar("escola"));
        assertEquals(148, contar("trecho_rodoviario"));
        // A trigger da V2 recalculou a extensão em UTM 23S
        assertEquals(0, jdbc.queryForObject("""
                SELECT count(*) FROM trecho_rodoviario
                WHERE extensao_km <> round((ST_Length(ST_Transform(geom, 31983)) / 1000)::numeric, 3)""", Integer.class));
    }

    @Test
    void bancoComDadosNaoRecebeDeNovo() {
        carga.carregarSeVazio(PASTA);
        assertTrue(carga.carregarSeVazio(PASTA).isEmpty());
        assertEquals(624, contar("escola"));
    }

    @Test
    void pastaSemOsArquivosNaoGravaNada() {
        assertTrue(carga.carregarSeVazio(Path.of("pasta-que-nao-existe")).isEmpty());
        assertEquals(0, contar("municipio"));
    }

    private int contar(String tabela) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabela, Integer.class);
    }
}
