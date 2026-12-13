package br.ufop.csi803.sbdg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import br.ufop.csi803.sbdg.web.TratadorErros;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Restrições de integridade espaciais no banco (Base de Conhecimento, seção 10). */
@Transactional
class RegrasEspaciaisTest extends TesteIntegracao {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void escolaForaDoMunicipioInformadoViolaRT() {
        // ponto em João Monlevade, mas com o código de Itabira
        var erro = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO escola (cod_inep, nome, cod_ibge, cod_dependencia, cod_situacao, localizacao, endereco, geom)
                VALUES (31000099, 'X', 3131703, 3, 1, 'urbana', 'Rua', ST_GeomFromText('POINT(-43.15 -19.65)', 4674))"""));
        assertEquals("rt_escola_municipio", TratadorErros.restricao(erro));
    }

    @Test
    void trechoQueCruzaADivisaViolaRT() {
        var erro = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO trecho_rodoviario (cod_ibge, cod_jurisdicao, cod_superficie, extensao_km, geom)
                VALUES (3131703, 'F', 'PAV', 1, ST_GeomFromText('MULTILINESTRING((-43.25 -19.65, -43.15 -19.65))', 4674))"""));
        assertEquals("rt_trecho_municipio", TratadorErros.restricao(erro));
    }

    @Test
    void trechoComAutointersecaoViolaR9() {
        var erro = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO trecho_rodoviario (cod_ibge, cod_jurisdicao, cod_superficie, extensao_km, geom)
                VALUES (3131703, 'F', 'PAV', 1, ST_GeomFromText(
                    'MULTILINESTRING((-43.29 -19.61, -43.21 -19.69, -43.21 -19.61, -43.29 -19.69))', 4674))"""));
        assertEquals("ck_trecho_simples", TratadorErros.restricao(erro));
    }

    @Test
    void municipioSobrepostoViolaR4() {
        // metade dentro de Itabira e metade dentro de João Monlevade
        var erro = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO municipio (cod_ibge, nome, uf, regiao_imediata, area_km2, populacao, geom)
                VALUES (3100001, 'Sobreposto', 'MG', 'X', 1, 0, ST_GeomFromText(
                    'MULTIPOLYGON(((-43.25 -19.68, -43.15 -19.68, -43.15 -19.62, -43.25 -19.62, -43.25 -19.68)))', 4674))"""));
        assertEquals("r4_municipio_subdivisao", TratadorErros.restricao(erro));
    }

    @Test
    void municipioVizinhoQueSoTocaADivisaAtendeR4() {
        // ao sul de Itabira, dividindo só a divisa em lat -19.70
        assertEquals(1, jdbc.update("""
                INSERT INTO municipio (cod_ibge, nome, uf, regiao_imediata, area_km2, populacao, geom)
                VALUES (3100002, 'Vizinho', 'MG', 'X', 1, 0, ST_GeomFromText(
                    'MULTIPOLYGON(((-43.30 -19.80, -43.20 -19.80, -43.20 -19.70, -43.30 -19.70, -43.30 -19.80)))', 4674))"""));
    }

    @Test
    void extensaoEhCalculadaEmUtm23S() {
        BigDecimal[] valores = jdbc.queryForObject("""
                SELECT extensao_km, round((ST_Length(ST_Transform(geom, 31983)) / 1000)::numeric, 3)
                FROM trecho_rodoviario WHERE id_trecho = 1""",
                (rs, n) -> new BigDecimal[] {rs.getBigDecimal(1), rs.getBigDecimal(2)});
        assertEquals(valores[1], valores[0]);
    }
}
