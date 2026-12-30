package br.com.mcpfarma.produto.dto;

import br.com.mcpfarma.estoque.Estoque;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;

public record EstoqueAdminDTO(
        Long produtoId,
        @JsonInclude(JsonInclude.Include.ALWAYS) Integer quantidade,
        OffsetDateTime atualizadoEm) {

    public static EstoqueAdminDTO de(Estoque estoque) {
        return new EstoqueAdminDTO(estoque.getProdutoId(), estoque.getQuantidade(), estoque.getAtualizadoEm());
    }
}
