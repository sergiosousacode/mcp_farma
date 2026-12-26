package br.com.mcpfarma.produto.dto;

import java.util.List;

public record ProdutoAdminPaginaDTO(
        List<ProdutoAdminDTO> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
