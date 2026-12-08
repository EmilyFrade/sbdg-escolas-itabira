package br.ufop.csi803.sbdg.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;
import org.locationtech.jts.geom.MultiLineString;

@Getter
@Setter
@Entity
public class TrechoRodoviario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer idTrecho;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cod_ibge")
    private Municipio municipio;

    private String codigo;

    private String codigoSnv;

    private String tipoTrecho;

    private String localInicial;

    private String localFinal;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cod_jurisdicao")
    private DominioJurisdicao jurisdicao;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cod_superficie")
    private DominioSuperficie superficie;

    /** Calculada pelo trigger trg_trecho_extensao (V2) a partir da geometria. */
    @Column(insertable = false, updatable = false, precision = 8, scale = 3)
    private BigDecimal extensaoKm;

    private MultiLineString geom;
}
