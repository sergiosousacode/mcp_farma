package br.com.mcpfarma.produto.dto;

import br.com.mcpfarma.preco.Preco;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PrecoAdminDTO(Long id, BigDecimal valor, OffsetDateTime registradoEm) {

    public static PrecoAdminDTO de(Preco preco) {
        return new PrecoAdminDTO(preco.getId(), preco.getValor(), preco.getRegistradoEm());
    }
}
