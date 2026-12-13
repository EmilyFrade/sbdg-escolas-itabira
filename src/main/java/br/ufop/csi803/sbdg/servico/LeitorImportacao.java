package br.ufop.csi803.sbdg.servico;

import br.ufop.csi803.sbdg.web.ErroNegocio;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lê o arquivo enviado (CSV ou GeoJSON) e devolve as linhas com os atributos e a
 * geometria em texto. Aqui só se faz a leitura: a limpeza e a validação ficam no
 * PostGIS (V4, fn_tratar_importacao).
 */
final class LeitorImportacao {

    static final int MAXIMO_LINHAS = 20_000;

    private static final Set<String> COLUNAS_GEOMETRIA = Set.of("geom", "geometry", "geometria", "wkt", "ewkt", "the_geom");
    private static final Map<String, String> SINONIMOS = Map.of(
            "lat", "latitude",
            "lon", "longitude",
            "lng", "longitude",
            "long", "longitude");

    record Linha(int numero, Map<String, String> dados, String geometria) {
    }

    /** Linhas lidas e, no GeoJSON, o SRID declarado no membro crs (null se não houver). */
    record Arquivo(List<Linha> linhas, Integer sridDeclarado) {
    }

    /** Registro do CSV e a linha física do arquivo em que ele começa. */
    private record Registro(int linha, List<String> campos) {
    }

    private LeitorImportacao() {
    }

    static Arquivo ler(String formato, byte[] conteudo, JsonMapper json) {
        String texto = decodificar(conteudo);
        Arquivo arquivo = "geojson".equals(formato) ? lerGeoJson(texto, json) : new Arquivo(lerCsv(texto), null);
        List<Linha> linhas = arquivo.linhas();
        if (linhas.isEmpty()) {
            throw erro("O arquivo não tem nenhuma linha de dados.");
        }
        if (linhas.size() > MAXIMO_LINHAS) {
            throw erro("O arquivo tem mais de " + MAXIMO_LINHAS + " linhas. Divida-o em partes menores.");
        }
        return arquivo;
    }

    /** UTF-8 quando possível; senão Windows-1252, comum em CSV salvo pelo Excel. */
    private static String decodificar(byte[] conteudo) {
        String texto;
        try {
            texto = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(conteudo))
                    .toString();
        } catch (CharacterCodingException e) {
            texto = new String(conteudo, Charset.forName("windows-1252"));
        }
        return texto.startsWith("﻿") ? texto.substring(1) : texto;
    }

    // ---------------------------------------------------------------- CSV

    private static List<Linha> lerCsv(String texto) {
        char separador = escolherSeparador(texto);
        List<Registro> registros = separarCsv(texto, separador);
        if (registros.isEmpty()) {
            throw erro("O arquivo está vazio.");
        }
        List<String> cabecalho = registros.getFirst().campos().stream().map(LeitorImportacao::normalizarColuna).toList();
        int colunaGeometria = -1;
        for (int i = 0; i < cabecalho.size(); i++) {
            if (COLUNAS_GEOMETRIA.contains(cabecalho.get(i))) {
                colunaGeometria = i;
            }
        }
        if (colunaGeometria < 0 && !(cabecalho.contains("latitude") && cabecalho.contains("longitude"))) {
            throw erro("O CSV precisa de uma coluna de geometria (geom ou wkt, em WKT/EWKT) "
                    + "ou das colunas latitude e longitude.");
        }

        List<Linha> linhas = new ArrayList<>();
        for (int r = 1; r < registros.size(); r++) {
            List<String> valores = registros.get(r).campos();
            if (valores.stream().allMatch(String::isBlank)) {
                continue;
            }
            Map<String, String> dados = new LinkedHashMap<>();
            String geometria = null;
            for (int i = 0; i < cabecalho.size() && i < valores.size(); i++) {
                if (i == colunaGeometria) {
                    geometria = valores.get(i);
                } else {
                    dados.put(cabecalho.get(i), valores.get(i));
                }
            }
            linhas.add(new Linha(registros.get(r).linha(), dados, geometria));
        }
        return linhas;
    }

    /** Vírgula ou ponto e vírgula, conforme o que aparecer mais no cabeçalho. */
    private static char escolherSeparador(String texto) {
        int fim = texto.indexOf('\n');
        String cabecalho = fim < 0 ? texto : texto.substring(0, fim);
        long virgulas = cabecalho.chars().filter(c -> c == ',').count();
        long pontosEVirgulas = cabecalho.chars().filter(c -> c == ';').count();
        return pontosEVirgulas > virgulas ? ';' : ',';
    }

    /**
     * CSV conforme a RFC 4180: campos entre aspas podem ter separador, aspas duplicadas e
     * quebras de linha. Cada registro guarda a linha física em que começa, que é a
     * mostrada no relatório.
     */
    private static List<Registro> separarCsv(String texto, char separador) {
        List<Registro> registros = new ArrayList<>();
        List<String> atual = new ArrayList<>();
        StringBuilder campo = new StringBuilder();
        boolean entreAspas = false;
        int linhaFisica = 1;
        int inicio = 1;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (entreAspas) {
                if (c == '"' && i + 1 < texto.length() && texto.charAt(i + 1) == '"') {
                    campo.append('"');
                    i++;
                } else if (c == '"') {
                    entreAspas = false;
                } else {
                    if (c == '\n' || (c == '\r' && (i + 1 >= texto.length() || texto.charAt(i + 1) != '\n'))) {
                        linhaFisica++;
                    }
                    campo.append(c);
                }
            } else if (c == '"') {
                entreAspas = true;
            } else if (c == separador) {
                atual.add(campo.toString());
                campo.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < texto.length() && texto.charAt(i + 1) == '\n') {
                    i++;
                }
                atual.add(campo.toString());
                campo.setLength(0);
                registros.add(new Registro(inicio, atual));
                atual = new ArrayList<>();
                inicio = ++linhaFisica;
            } else {
                campo.append(c);
            }
        }
        if (entreAspas) {
            throw erro("O CSV tem aspas sem fechamento.");
        }
        if (!campo.isEmpty() || !atual.isEmpty()) {
            atual.add(campo.toString());
            registros.add(new Registro(inicio, atual));
        }
        return registros;
    }

    // ------------------------------------------------------------ GeoJSON

    private static Arquivo lerGeoJson(String texto, JsonMapper json) {
        JsonNode raiz;
        try {
            raiz = json.readTree(texto);
        } catch (JacksonException e) {
            throw erro("O arquivo não é um JSON válido.");
        }
        List<JsonNode> feicoes = new ArrayList<>();
        String tipo = raiz.path("type").asString("");
        if ("FeatureCollection".equals(tipo)) {
            raiz.path("features").forEach(feicoes::add);
        } else if ("Feature".equals(tipo)) {
            feicoes.add(raiz);
        } else {
            throw erro("O GeoJSON deve ser uma FeatureCollection ou uma Feature.");
        }

        List<Linha> linhas = new ArrayList<>();
        for (int i = 0; i < feicoes.size(); i++) {
            JsonNode feicao = feicoes.get(i);
            Map<String, String> dados = new LinkedHashMap<>();
            feicao.path("properties").properties().forEach(p -> {
                JsonNode valor = p.getValue();
                if (!valor.isNull()) {
                    dados.put(normalizarColuna(p.getKey()), valor.isValueNode() ? valor.asString() : valor.toString());
                }
            });
            JsonNode geometria = feicao.get("geometry");
            linhas.add(new Linha(i + 1, dados, geometria == null || geometria.isNull() ? null : geometria.toString()));
        }
        return new Arquivo(linhas, sridDeclarado(raiz.path("crs")));
    }

    /**
     * SRID do membro crs (GeoJSON de 2008), como "EPSG:31983" ou
     * "urn:ogc:def:crs:EPSG::31983". CRS84 é o WGS 84 em longitude e latitude (4326).
     * Sem crs, vale o SRID escolhido na tela; a RFC 7946 fixa o WGS 84.
     */
    static Integer sridDeclarado(JsonNode crs) {
        String nome = crs.path("properties").path("name").asString("").trim();
        if (nome.isEmpty()) {
            return null;
        }
        if (nome.toUpperCase(Locale.ROOT).endsWith("CRS84")) {
            return 4326;
        }
        Matcher m = Pattern.compile("EPSG:+(?:[0-9.]*:)?(\\d+)$",
                Pattern.CASE_INSENSITIVE).matcher(nome);
        if (!m.find()) {
            throw erro("O membro crs do GeoJSON (\"" + nome + "\") não indica um código EPSG.");
        }
        return Integer.valueOf(m.group(1));
    }

    // -------------------------------------------------------------- comum

    /** "Código INEP", "codInep" e "COD_INEP" viram "cod_inep". */
    static String normalizarColuna(String nome) {
        String semAcento = Normalizer.normalize(nome.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String chave = semAcento.replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        return SINONIMOS.getOrDefault(chave, chave);
    }

    private static ErroNegocio erro(String mensagem) {
        return ErroNegocio.campo("arquivo", mensagem);
    }
}
