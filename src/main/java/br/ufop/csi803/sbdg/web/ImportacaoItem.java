package br.ufop.csi803.sbdg.web;

import java.util.List;

public record ImportacaoItem(
        Integer linha,
        String situacao,
        String acao,
        Long chave,
        String rotulo,
        String municipio,
        List<String> correcoes,
        List<String> erros) {
}
