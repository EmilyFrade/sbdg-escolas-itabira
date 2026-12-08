package br.ufop.csi803.sbdg.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** O município sai do traçado e a extensão é calculada pelo banco. */
public record TrechoRequisicao(
        @Size(max = 10, message = "Use no máximo 10 caracteres.")
        String codigo,

        @Size(max = 15, message = "Use no máximo 15 caracteres.")
        String codigoSnv,

        @Size(max = 20, message = "Use no máximo 20 caracteres.")
        String tipoTrecho,

        @Size(max = 100, message = "Use no máximo 100 caracteres.")
        String localInicial,

        @Size(max = 100, message = "Use no máximo 100 caracteres.")
        String localFinal,

        @NotBlank(message = "Escolha a jurisdição.")
        @Size(max = 1, message = "A jurisdição informada não existe.")
        String codJurisdicao,

        @NotBlank(message = "Escolha a superfície.")
        @Size(max = 3, message = "A superfície informada não existe.")
        String codSuperficie,

        JsonNode geom) {
}
