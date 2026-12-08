package br.ufop.csi803.sbdg.web;

import java.time.OffsetDateTime;
import org.locationtech.jts.geom.Point;

public record EscolaResposta(
        Long codInep,
        String nome,
        Integer codIbge,
        String municipio,
        Short codDependencia,
        String dependencia,
        Short codSituacao,
        String situacao,
        String localizacao,
        String endereco,
        String bairro,
        String cep,
        OffsetDateTime dtAtualizacao,
        Point geom) {
}
