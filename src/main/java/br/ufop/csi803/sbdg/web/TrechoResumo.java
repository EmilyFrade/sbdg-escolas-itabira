package br.ufop.csi803.sbdg.web;

import java.math.BigDecimal;

/** Item da listagem, sem geometria: há traçados com milhares de pontos. */
public record TrechoResumo(
        Integer idTrecho,
        Integer codIbge,
        String municipio,
        String codigo,
        String codigoSnv,
        String tipoTrecho,
        String localInicial,
        String localFinal,
        String codJurisdicao,
        String jurisdicao,
        String codSuperficie,
        String superficie,
        BigDecimal extensaoKm) {
}
