package br.ufop.csi803.sbdg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.ufop.csi803.sbdg.servico.ImportacaoService;
import br.ufop.csi803.sbdg.web.ErroNegocio;
import br.ufop.csi803.sbdg.web.ImportacaoItem;
import br.ufop.csi803.sbdg.web.ImportacaoResumo;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;

/** Carga, limpeza, validação e efetivação (V4 e V6; Base, seções 10, 14.1 e 14.2). */
@Transactional
class ImportacaoTest extends TesteIntegracao {

    // Linha 1: cabeçalho. O nome da linha 3 tem uma quebra de linha entre aspas,
    // então o registro seguinte começa na linha física 5.
    private static final String CSV_ESCOLAS = """
            cod_inep;nome;cod_dependencia;cod_situacao;localizacao;endereco;bairro;cep;latitude;longitude
            32000001;VALIDA;3;1;urbana;Rua A;Centro;35900000;-19,66;-43,26
            32000002;"CORRIGIDA
            COM QUEBRA";3;1;URBANA;Rua B;;35900-001;-19,67;-43,27
            32000003;FORA;3;1;urbana;Rua C;;;-20,5;-44,5
            123;INEP CURTO;3;1;urbana;Rua D;;;-19,66;-43,26
            32000005;DEP INVALIDA;9;1;urbana;Rua E;;;-19,66;-43,26
            32000001;REPETIDA;3;1;urbana;Rua F;;;-19,66;-43,26
            32000007;LATLON RUIM;3;1;urbana;Rua G;;;abc;-43,26
            """;

    @Autowired
    ImportacaoService importacoes;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void csvTemLinhasValidasCorrigidasERejeitadas() {
        ImportacaoResumo resumo = importar("escolas.csv", CSV_ESCOLAS, "escola", 4674);
        assertEquals(7, resumo.total());
        assertEquals(1, resumo.validas());
        assertEquals(1, resumo.corrigidas());
        assertEquals(5, resumo.rejeitadas());

        Map<Integer, ImportacaoItem> itens = itens(resumo.idImportacao());
        assertEquals("valido", itens.get(2).situacao());
        assertEquals("corrigido", itens.get(3).situacao());
        assertTrue(contem(itens.get(3).correcoes(), "CEP"));
        assertTrue(contem(itens.get(3).correcoes(), "Localização"));
        // Números das linhas físicas, contando a quebra dentro das aspas
        assertTrue(contem(itens.get(5).erros(), "fora dos municípios"));
        assertTrue(contem(itens.get(6).erros(), "8 dígitos"));
        assertTrue(contem(itens.get(7).erros(), "Dependência"));
        assertTrue(contem(itens.get(8).erros(), "repetida no arquivo"));
        // V6: mensagem em português, sem o texto interno do PostgreSQL
        assertTrue(contem(itens.get(9).erros(), "não é um número"));
    }

    @Test
    void efetivacaoGravaAsLinhasAceitasUmaVezSo() {
        ImportacaoResumo resumo = importar("escolas.csv", CSV_ESCOLAS, "escola", 4674);
        importacoes.efetivar(resumo.idImportacao());
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM escola WHERE cod_inep IN (32000001, 32000002)", Integer.class));
        assertEquals("35900001", jdbc.queryForObject("SELECT cep FROM escola WHERE cod_inep = 32000002", String.class));

        ErroNegocio erro = assertThrows(ErroNegocio.class, () -> importacoes.efetivar(resumo.idImportacao()));
        assertEquals(HttpStatus.CONFLICT, erro.getStatus());
        // Uma importação gravada não pode mais ser descartada
        erro = assertThrows(ErroNegocio.class, () -> importacoes.descartar(resumo.idImportacao()));
        assertEquals(HttpStatus.CONFLICT, erro.getStatus());
        assertEquals("efetivada", importacoes.buscar(resumo.idImportacao()).situacao());
    }

    @Test
    void geoJsonUsaOCrsDeclaradoNoArquivo() {
        String xy = jdbc.queryForObject("""
                SELECT ST_X(p) || ', ' || ST_Y(p)
                FROM ST_Transform(ST_SetSRID(ST_MakePoint(-43.26, -19.66), 4674), 31983) p""", String.class);
        String geojson = """
                {"type": "FeatureCollection",
                 "crs": {"type": "name", "properties": {"name": "urn:ogc:def:crs:EPSG::31983"}},
                 "features": [{"type": "Feature",
                   "properties": {"cod_inep": 32000010, "nome": "UTM", "cod_dependencia": 3, "cod_situacao": 1,
                                  "localizacao": "urbana", "endereco": "Rua"},
                   "geometry": {"type": "Point", "coordinates": [%s]}}]}""".formatted(xy);

        // A tela mandou 4674, mas o arquivo declara 31983
        ImportacaoResumo resumo = importar("utm.geojson", geojson, "escola", 4674);
        assertEquals(31983, resumo.sridOrigem());
        ImportacaoItem item = itens(resumo.idImportacao()).get(1);
        assertEquals("corrigido", item.situacao());
        assertTrue(contem(item.correcoes(), "EPSG:31983"));
        assertEquals("Itabira", item.municipio());
    }

    @Test
    void trechoComAutointersecaoEhRejeitadoPelaR9() {
        String geojson = """
                {"type": "FeatureCollection", "features": [{"type": "Feature",
                  "properties": {"codigo": "BR-999", "cod_jurisdicao": "F", "cod_superficie": "pav"},
                  "geometry": {"type": "LineString",
                    "coordinates": [[-43.29, -19.61], [-43.21, -19.69], [-43.21, -19.61], [-43.29, -19.69]]}}]}""";
        ImportacaoResumo resumo = importar("trechos.geojson", geojson, "trecho", 4326);
        ImportacaoItem item = itens(resumo.idImportacao()).get(1);
        assertEquals("rejeitado", item.situacao());
        assertTrue(contem(item.erros(), "R9"));
    }

    @Test
    void geometriaIlegivelTemMensagemEmPortugues() {
        String csv = "cod_inep,nome,cod_dependencia,cod_situacao,localizacao,endereco,geom\n"
                + "32000020,X,3,1,urbana,Rua,PONTO(1 2)\n";
        ImportacaoResumo resumo = importar("escolas.csv", csv, "escola", 4674);
        ImportacaoItem item = itens(resumo.idImportacao()).get(2);
        assertTrue(contem(item.erros(), "não está em WKT nem em EWKT"), item.erros().toString());
    }

    private ImportacaoResumo importar(String nome, String conteudo, String camada, int srid) {
        var arquivo = new MockMultipartFile("arquivo", nome, "text/plain", conteudo.getBytes(StandardCharsets.UTF_8));
        return importacoes.importar(arquivo, camada, srid, null);
    }

    private Map<Integer, ImportacaoItem> itens(int id) {
        return importacoes.listarItens(id, null, PageRequest.of(0, 100)).getContent().stream()
                .collect(Collectors.toMap(ImportacaoItem::linha, Function.identity()));
    }

    private static boolean contem(java.util.List<String> textos, String trecho) {
        return textos.stream().anyMatch(t -> t.contains(trecho));
    }
}
