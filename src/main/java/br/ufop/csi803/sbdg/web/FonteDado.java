package br.ufop.csi803.sbdg.web;

public record FonteDado(
        String camada,
        String titulo,
        String orgao,
        String obtidoDe,
        String dataReferencia,
        String representacao,
        Integer srid,
        String escala,
        String formato,
        String metodoCaptura,
        String tratamentos) {
}
