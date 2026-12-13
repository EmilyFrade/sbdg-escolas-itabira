package br.ufop.csi803.sbdg.web;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Resposta de uma consulta espacial.
 *
 * @param resultado  FeatureCollection; as propriedades de cada feature são as colunas da tabela
 * @param referencia FeatureCollection de contexto para o mapa (rodovia, faixa, município, ponto)
 * @param colunas    ordem e rótulo das colunas da tabela
 * @param resumo     números de destaque, em pares rótulo → valor
 * @param sql        texto da consulta executada, com os parâmetros nomeados
 * @param parametros valores dos parâmetros usados no SQL
 * @param base       seções da Base de Conhecimento em que a consulta se apoia
 */
public record ConsultaResultado(
        String titulo,
        String tecnica,
        String base,
        List<Coluna> colunas,
        Map<String, Object> resumo,
        JsonNode resultado,
        JsonNode referencia,
        String sql,
        Map<String, Object> parametros) {

    public record Coluna(String chave, String rotulo) {
    }
}
