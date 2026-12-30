package br.com.mcpfarma.produto.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import tools.jackson.databind.JsonNode;

public record EstoqueAdminEntradaDTO(int quantidade) {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static EstoqueAdminEntradaDTO deJson(JsonNode corpo) {
        JsonNode quantidade = corpo.path("quantidade");
        if (!quantidade.isIntegralNumber() || !quantidade.canConvertToInt()) {
            throw new IllegalArgumentException("Quantidade deve ser um número inteiro de 32 bits.");
        }
        return new EstoqueAdminEntradaDTO(quantidade.asInt());
    }
}
