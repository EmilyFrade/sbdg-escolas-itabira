package br.ufop.csi803.sbdg.servico;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.PGConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Carga inicial dos dados tratados (municípios, escolas e trechos) quando o banco está vazio,
 * para que o sistema entre no ar sem ninguém usar o psql ou outra interface do SGBD
 * (Base de Conhecimento, seção 0: o SBDG precisa de interface própria).
 *
 * <p>Usa o COPY do PostgreSQL (seção 14.1, inserção em lote) sobre os mesmos CSV de
 * db/seed/dados/tratados que o carga.sql lê. As geometrias vêm em EWKT com SRID 4674, e as
 * restrições do banco valem durante a carga: R4 nos municípios (V7), RT nas escolas e nos
 * trechos (V4), R9 e a extensão calculada em UTM 23S (V2). Tudo numa transação só: se uma
 * linha falhar, nada é gravado.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CargaInicialService {

    /** Arquivo e colunas de cada tabela, na ordem das chaves estrangeiras. */
    private static final Map<String, String> TABELAS = new LinkedHashMap<>();

    static {
        TABELAS.put("municipio.csv",
                "municipio (cod_ibge, nome, uf, regiao_imediata, area_km2, populacao, geom)");
        TABELAS.put("escola.csv",
                "escola (cod_inep, nome, cod_ibge, cod_dependencia, cod_situacao, localizacao, endereco, bairro, cep, geom)");
        TABELAS.put("trecho_rodoviario.csv",
                "trecho_rodoviario (id_trecho, cod_ibge, codigo, codigo_snv, tipo_trecho, local_inicial, local_final,"
                        + " cod_jurisdicao, cod_superficie, extensao_km, geom)");
    }

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;

    /**
     * Carrega os três CSV da pasta se não houver nenhum município. Devolve as linhas gravadas
     * por tabela, ou um mapa vazio se o banco já tinha dados ou a pasta não tem os arquivos.
     */
    @Transactional
    public Map<String, Long> carregarSeVazio(Path pasta) {
        Integer municipios = jdbc.queryForObject("SELECT count(*) FROM municipio", Integer.class);
        if (municipios != null && municipios > 0) {
            return Map.of();
        }
        List<Path> arquivos = TABELAS.keySet().stream().map(pasta::resolve).toList();
        if (!arquivos.stream().allMatch(Files::isRegularFile)) {
            log.warn("Banco vazio, mas faltam os CSV da carga inicial em {}. Confira a propriedade sbdg.carga.pasta.",
                    pasta.toAbsolutePath());
            return Map.of();
        }

        // A conexão da transação atual, para o COPY e o rollback valerem juntos
        Connection conexao = DataSourceUtils.getConnection(dataSource);
        Map<String, Long> gravadas = new LinkedHashMap<>();
        try {
            var copy = conexao.unwrap(PGConnection.class).getCopyAPI();
            for (Map.Entry<String, String> tabela : TABELAS.entrySet()) {
                try (Reader leitor = Files.newBufferedReader(pasta.resolve(tabela.getKey()), StandardCharsets.UTF_8)) {
                    long linhas = copy.copyIn("COPY " + tabela.getValue()
                            + " FROM STDIN WITH (FORMAT csv, HEADER true, ENCODING 'UTF8')", leitor);
                    gravadas.put(tabela.getKey().replace(".csv", ""), linhas);
                }
            }
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("A carga inicial falhou e nada foi gravado: " + e.getMessage(), e);
        }
        jdbc.execute("ANALYZE municipio, escola, trecho_rodoviario");
        return gravadas;
    }
}
