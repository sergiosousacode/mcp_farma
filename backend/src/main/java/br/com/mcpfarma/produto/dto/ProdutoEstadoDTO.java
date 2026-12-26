package br.com.mcpfarma.produto.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import tools.jackson.databind.JsonNode;

public record ProdutoEstadoDTO(boolean ativo, boolean publicavel) {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ProdutoEstadoDTO deJson(JsonNode corpo) {
        JsonNode ativo = corpo.path("ativo");
        JsonNode publicavel = corpo.path("publicavel");
        if (!ativo.isBoolean() || !publicavel.isBoolean()) {
            throw new IllegalArgumentException("Ativo e publicável devem ser booleanos.");
        }
        return new ProdutoEstadoDTO(ativo.asBoolean(), publicavel.asBoolean());
    }
}
