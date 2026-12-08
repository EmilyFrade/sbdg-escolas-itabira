package br.ufop.csi803.sbdg.web;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.locationtech.jts.geom.MultiLineString;

public record TrechoResposta(@JsonUnwrapped TrechoResumo atributos, MultiLineString geom) {
}
