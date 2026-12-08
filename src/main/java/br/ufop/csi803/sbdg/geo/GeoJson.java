package br.ufop.csi803.sbdg.geo;

import br.ufop.csi803.sbdg.web.ErroNegocio;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.MultiLineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.geojson.GeoJsonReader;
import org.locationtech.jts.io.geojson.GeoJsonWriter;
import tools.jackson.databind.JsonNode;

/** Conversão entre GeoJSON (API) e JTS (entidades), sempre em EPSG:4674. */
public final class GeoJson {

    public static final int SRID = 4674;

    /** Mesma precisão dos dados originais. */
    private static final int CASAS_DECIMAIS = 9;

    private GeoJson() {
    }

    public static String escrever(Geometry geometria) {
        GeoJsonWriter writer = new GeoJsonWriter(CASAS_DECIMAIS);
        writer.setEncodeCRS(false);
        return writer.write(geometria);
    }

    public static Point lerPonto(JsonNode json) {
        if (ler(json, "Marque o ponto da escola no mapa.") instanceof Point ponto) {
            return ponto;
        }
        throw erro("A geometria da escola deve ser um ponto (Point).");
    }

    /** Aceita LineString ou MultiLineString; a tabela guarda sempre MultiLineString. */
    public static MultiLineString lerLinha(JsonNode json) {
        Geometry geometria = ler(json, "Desenhe o traçado do trecho no mapa.");
        if (geometria instanceof MultiLineString multi) {
            return multi;
        }
        if (geometria instanceof LineString linha) {
            MultiLineString multi = linha.getFactory().createMultiLineString(new LineString[] {linha});
            multi.setSRID(SRID);
            return multi;
        }
        throw erro("A geometria do trecho deve ser uma linha (LineString ou MultiLineString).");
    }

    private static Geometry ler(JsonNode json, String mensagemSeVazia) {
        if (json == null || json.isNull()) {
            throw erro(mensagemSeVazia);
        }
        Geometry geometria;
        try {
            geometria = new GeoJsonReader().read(json.toString());
        } catch (ParseException | RuntimeException e) {
            throw erro("A geometria não está em um GeoJSON válido.");
        }
        if (geometria == null || geometria.isEmpty() || !geometria.isValid()) {
            throw erro("A geometria é vazia ou inválida.");
        }
        // As colunas são 2D: descarta a altitude, se vier.
        geometria.apply((Coordinate c) -> c.setZ(Coordinate.NULL_ORDINATE));
        geometria.setSRID(SRID);
        return geometria;
    }

    private static ErroNegocio erro(String mensagem) {
        return ErroNegocio.campo("geom", mensagem);
    }
}
