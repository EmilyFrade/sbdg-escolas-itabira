package br.ufop.csi803.sbdg.geo;

import org.locationtech.jts.geom.Geometry;
import org.springframework.boot.jackson.JacksonComponent;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/** Faz qualquer geometria JTS sair como GeoJSON nas respostas da API. */
@JacksonComponent
public class GeometrySerializer extends ValueSerializer<Geometry> {

    @Override
    public void serialize(Geometry geometria, JsonGenerator gerador, SerializationContext contexto) {
        gerador.writeRawValue(GeoJson.escrever(geometria));
    }
}
