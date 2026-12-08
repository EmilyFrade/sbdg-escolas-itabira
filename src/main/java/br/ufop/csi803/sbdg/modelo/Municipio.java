package br.ufop.csi803.sbdg.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.MultiPolygon;

@Getter
@Entity
public class Municipio {

    @Id
    private Integer codIbge;

    private String nome;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 2)
    private String uf;

    private String regiaoImediata;

    @Column(name = "area_km2", precision = 10, scale = 3)
    private BigDecimal areaKm2;

    private Integer populacao;

    private MultiPolygon geom;
}
