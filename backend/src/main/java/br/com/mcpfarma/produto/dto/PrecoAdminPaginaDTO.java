package br.com.mcpfarma.produto.dto;

import java.util.List;

public record PrecoAdminPaginaDTO(
        List<PrecoAdminDTO> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
