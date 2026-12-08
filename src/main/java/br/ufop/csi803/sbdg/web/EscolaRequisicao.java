package br.ufop.csi803.sbdg.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** O município não é informado: sai da posição do ponto. */
public record EscolaRequisicao(
        @NotNull(message = "Informe o código INEP.")
        @Min(value = 10000000, message = "O código INEP deve ter 8 dígitos.")
        @Max(value = 99999999, message = "O código INEP deve ter 8 dígitos.")
        Long codInep,

        @NotBlank(message = "Informe o nome.")
        @Size(max = 150, message = "Use no máximo 150 caracteres.")
        String nome,

        @NotNull(message = "Escolha a dependência administrativa.")
        Short codDependencia,

        @NotNull(message = "Escolha a situação.")
        Short codSituacao,

        @NotNull(message = "Escolha a localização.")
        @Pattern(regexp = "urbana|rural", message = "A localização deve ser urbana ou rural.")
        String localizacao,

        @NotBlank(message = "Informe o endereço.")
        @Size(max = 200, message = "Use no máximo 200 caracteres.")
        String endereco,

        @Size(max = 100, message = "Use no máximo 100 caracteres.")
        String bairro,

        @Pattern(regexp = "([0-9]{8})?", message = "O CEP deve ter 8 dígitos.")
        String cep,

        JsonNode geom) {
}
