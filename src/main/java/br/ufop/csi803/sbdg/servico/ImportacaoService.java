package br.ufop.csi803.sbdg.servico;

import br.ufop.csi803.sbdg.web.ErroNegocio;
import br.ufop.csi803.sbdg.web.FonteDado;
import br.ufop.csi803.sbdg.web.ImportacaoItem;
import br.ufop.csi803.sbdg.web.ImportacaoResumo;
import java.io.IOException;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Importação em três passos: carga do arquivo numa área intermediária, limpeza e
 * validação no PostGIS (fn_tratar_importacao) e efetivação nas tabelas finais
 * (fn_efetivar_importacao). Ver V4__importacao.sql.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ImportacaoService {

    private static final List<String> CAMADAS = List.of("escola", "trecho");

    private static final DataClassRowMapper<ImportacaoResumo> RESUMO = new DataClassRowMapper<>(ImportacaoResumo.class);

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public ImportacaoResumo importar(MultipartFile arquivo, String camada, Integer srid, String fonte) {
        if (!CAMADAS.contains(camada)) {
            throw ErroNegocio.campo("camada", "Escolha a camada: escolas ou trechos.");
        }
        if (!sridExiste(srid)) {
            throw ErroNegocio.campo("srid", "Este SRID não existe na tabela spatial_ref_sys.");
        }
        String limpa = Textos.limpar(fonte);
        if (limpa != null && limpa.length() > 200) {
            throw ErroNegocio.campo("fonte", "Use no máximo 200 caracteres.");
        }
        if (arquivo == null || arquivo.isEmpty()) {
            throw ErroNegocio.campo("arquivo", "Escolha um arquivo CSV ou GeoJSON.");
        }
        String nome = arquivo.getOriginalFilename() == null ? "arquivo" : arquivo.getOriginalFilename();
        String formato = formato(nome);

        LeitorImportacao.Arquivo lido;
        try {
            lido = LeitorImportacao.ler(formato, arquivo.getBytes(), json);
        } catch (IOException e) {
            throw ErroNegocio.campo("arquivo", "Não foi possível ler o arquivo enviado.");
        }
        List<LeitorImportacao.Linha> linhas = lido.linhas();
        // O crs declarado no GeoJSON vale mais que o SRID escolhido na tela
        if (lido.sridDeclarado() != null) {
            if (!sridExiste(lido.sridDeclarado())) {
                throw ErroNegocio.campo("arquivo",
                        "O crs do GeoJSON (EPSG:" + lido.sridDeclarado() + ") não existe na tabela spatial_ref_sys.");
            }
            srid = lido.sridDeclarado();
        }

        Integer id = jdbc.queryForObject("""
                INSERT INTO importacao (camada, arquivo, formato, fonte, srid_origem)
                VALUES (?, ?, ?, ?, ?) RETURNING id_importacao""",
                Integer.class, camada, abreviar(nome, 200), formato, limpa, srid);
        jdbc.batchUpdate(
                "INSERT INTO importacao_item (id_importacao, linha, dados, geom_texto) VALUES (?, ?, CAST(? AS jsonb), ?)",
                linhas, 500, (ps, linha) -> {
                    ps.setInt(1, id);
                    ps.setInt(2, linha.numero());
                    ps.setString(3, json.writeValueAsString(linha.dados()));
                    ps.setString(4, linha.geometria());
                });
        jdbc.queryForObject("SELECT fn_tratar_importacao(?)", Integer.class, id);
        return buscar(id);
    }

    @Transactional(readOnly = true)
    public List<ImportacaoResumo> listar() {
        return jdbc.query("SELECT * FROM importacao ORDER BY id_importacao DESC", RESUMO);
    }

    @Transactional(readOnly = true)
    public ImportacaoResumo buscar(Integer id) {
        return jdbc.query("SELECT * FROM importacao WHERE id_importacao = ?", RESUMO, id).stream()
                .findFirst()
                .orElseThrow(() -> ErroNegocio.naoEncontrado("Importação não encontrada."));
    }

    @Transactional(readOnly = true)
    public Page<ImportacaoItem> listarItens(Integer id, String situacao, Pageable pagina) {
        buscar(id);
        String filtro = Textos.limpar(situacao);
        Long total = jdbc.queryForObject("""
                SELECT count(*) FROM importacao_item
                WHERE id_importacao = ? AND (CAST(? AS text) IS NULL OR situacao = ?)""",
                Long.class, id, filtro, filtro);
        List<ImportacaoItem> itens = jdbc.query("""
                SELECT i.linha, i.situacao, i.acao, i.chave, m.nome AS municipio, i.correcoes, i.erros,
                       coalesce(i.dados ->> 'nome',
                                nullif(concat_ws(' · ', i.dados ->> 'codigo', i.dados ->> 'local_inicial'), '')) AS rotulo
                FROM importacao_item i LEFT JOIN municipio m ON m.cod_ibge = i.cod_ibge
                WHERE i.id_importacao = ? AND (CAST(? AS text) IS NULL OR i.situacao = ?)
                ORDER BY i.linha LIMIT ? OFFSET ?""",
                (rs, n) -> new ImportacaoItem(
                        rs.getInt("linha"), rs.getString("situacao"), rs.getString("acao"),
                        rs.getObject("chave", Long.class), rs.getString("rotulo"), rs.getString("municipio"),
                        lista(rs, "correcoes"), lista(rs, "erros")),
                id, filtro, filtro, pagina.getPageSize(), pagina.getOffset());
        return new PageImpl<>(itens, pagina, total);
    }

    /** As geometrias tratadas em GeoJSON, montado pelo PostGIS (Base de Conhecimento, seção 14.5). */
    @Transactional(readOnly = true)
    public String geometrias(Integer id) {
        buscar(id);
        return jdbc.queryForObject("""
                SELECT json_build_object('type', 'FeatureCollection', 'features', coalesce(json_agg(
                         json_build_object('type', 'Feature',
                           'geometry', ST_AsGeoJSON(geom, 7, 0)::json,
                           'properties', json_build_object('linha', linha, 'situacao', situacao,
                               'rotulo', coalesce(dados ->> 'nome', dados ->> 'codigo'),
                               'erros', erros, 'correcoes', correcoes))
                         ORDER BY linha), '[]'::json))::text
                FROM importacao_item WHERE id_importacao = ? AND geom IS NOT NULL""", String.class, id);
    }

    public ImportacaoResumo efetivar(Integer id) {
        exigirPendente(id);
        jdbc.queryForObject("SELECT fn_efetivar_importacao(?)", Integer.class, id);
        return buscar(id);
    }

    public ImportacaoResumo descartar(Integer id) {
        exigirPendente(id);
        jdbc.update("UPDATE importacao SET situacao = 'descartada' WHERE id_importacao = ?", id);
        return buscar(id);
    }

    @Transactional(readOnly = true)
    public List<FonteDado> fontes() {
        return jdbc.query("""
                SELECT * FROM fonte_dado
                ORDER BY array_position(ARRAY['municipio', 'escola', 'trecho']::varchar[], camada)""",
                new DataClassRowMapper<>(FonteDado.class));
    }

    /**
     * Trava a importação (FOR UPDATE) antes de conferir a situação. Assim, gravar e descartar
     * a mesma importação ao mesmo tempo ficam em fila: a segunda operação espera a primeira
     * terminar, lê a situação já atualizada e recusa.
     */
    private void exigirPendente(Integer id) {
        buscar(id); // 404 se não existir
        String situacao = jdbc.queryForObject(
                "SELECT situacao FROM importacao WHERE id_importacao = ? FOR UPDATE", String.class, id);
        if (!"pendente".equals(situacao)) {
            throw ErroNegocio.conflito("situacao", "Esta importação já está " + situacao + ".");
        }
    }

    private boolean sridExiste(Integer srid) {
        return srid != null && Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM spatial_ref_sys WHERE srid = ?)", Boolean.class, srid));
    }

    private static String formato(String nome) {
        String minusculo = nome.toLowerCase(Locale.ROOT);
        if (minusculo.endsWith(".csv") || minusculo.endsWith(".txt")) {
            return "csv";
        }
        if (minusculo.endsWith(".geojson") || minusculo.endsWith(".json")) {
            return "geojson";
        }
        throw ErroNegocio.campo("arquivo", "Envie um arquivo .csv ou .geojson.");
    }

    private static String abreviar(String texto, int tamanho) {
        return texto.length() <= tamanho ? texto : texto.substring(0, tamanho);
    }

    private static List<String> lista(ResultSet rs, String coluna) throws SQLException {
        Array array = rs.getArray(coluna);
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }
}
