package br.ufop.csi803.sbdg.web;

import java.time.OffsetDateTime;

public record ImportacaoResumo(
        Integer idImportacao,
        String camada,
        String arquivo,
        String formato,
        String fonte,
        Integer sridOrigem,
        String situacao,
        OffsetDateTime dtEnvio,
        OffsetDateTime dtEfetivacao,
        Integer total,
        Integer validas,
        Integer corrigidas,
        Integer rejeitadas,
        Integer novas,
        Integer existentes) {
}
