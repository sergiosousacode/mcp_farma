
package br.com.mcpfarma.mcp;

import br.com.mcpfarma.produto.ProdutoConsultaService;
import br.com.mcpfarma.produto.dto.ProdutoDivulgavelDTO;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ProdutoMcpTools {

    private final ProdutoConsultaService produtoConsultaService;

    public ProdutoMcpTools(ProdutoConsultaService produtoConsultaService) {
        this.produtoConsultaService = produtoConsultaService;
    }

    @Tool(
        name = "consultar_produto_por_ean",
        description = "Consulta um produto ativo e autorizado para divulgação pelo código EAN."
    )
    public ProdutoDivulgavelDTO consultarProdutoPorEan(String ean) {

        return produtoConsultaService
                .buscarPublicavelPorEan(ean)
                .orElse(null);
    }

    @Tool(
        name = "buscar_produtos_por_nome",
        description = "Busca até 20 produtos ativos e autorizados para divulgação por parte do nome comercial, ignorando maiúsculas e minúsculas."
    )
    public List<ProdutoDivulgavelDTO> buscarProdutosPorNome(
            @ToolParam(required = false, description = "Nome comercial completo ou parcial") String nome) {
        return produtoConsultaService.buscarPublicaveisPorNome(nome);
    }
}
