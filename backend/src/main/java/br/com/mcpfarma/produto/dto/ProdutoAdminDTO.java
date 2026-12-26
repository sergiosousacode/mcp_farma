package br.com.mcpfarma.produto.dto;

import br.com.mcpfarma.produto.Produto;

import java.time.OffsetDateTime;

public record ProdutoAdminDTO(
        Long id,
        String codigoInterno,
        String ean,
        String nome,
        String apresentacao,
        String principioAtivo,
        String concentracao,
        String fabricante,
        String registroMs,
        boolean sujeitoPrescricao,
        boolean ativo,
        boolean publicavel,
        OffsetDateTime criadoEm) {

    public static ProdutoAdminDTO de(Produto produto) {
        return new ProdutoAdminDTO(
                produto.getId(),
                produto.getCodigoInterno(),
                produto.getEan(),
                produto.getNome(),
                produto.getApresentacao(),
                produto.getPrincipioAtivo(),
                produto.getConcentracao(),
                produto.getFabricante(),
                produto.getRegistroMs(),
                produto.isSujeitoPrescricao(),
                produto.isAtivo(),
                produto.isPublicavel(),
                produto.getCriadoEm());
    }
}
