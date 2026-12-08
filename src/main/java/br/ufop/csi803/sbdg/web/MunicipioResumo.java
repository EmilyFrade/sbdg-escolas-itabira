package br.ufop.csi803.sbdg.web;

import java.math.BigDecimal;

public record MunicipioResumo(
        Integer codIbge,
        String nome,
        String uf,
        String regiaoImediata,
        BigDecimal areaKm2,
        Integer populacao) {
}
