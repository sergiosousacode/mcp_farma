
package br.com.mcpfarma.mcp;

import br.com.mcpfarma.produto.ProdutoConsultaService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallbackProvider;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class McpToolsConfigTest {

    @Test
    void deveRegistrarFerramentasDeBuscaPorNomeEConsultaPorEan() {
        ProdutoConsultaService service =
                mock(ProdutoConsultaService.class);

        ProdutoMcpTools tools = new ProdutoMcpTools(service);

        ToolCallbackProvider provider =
                new McpToolsConfig()
                        .produtoToolCallbackProvider(tools);

        var callbacks = provider.getToolCallbacks();

        assertEquals(2, callbacks.length);

        assertEquals(
                Set.of("consultar_produto_por_ean", "buscar_produtos_por_nome"),
                Arrays.stream(callbacks)
                        .map(callback -> callback.getToolDefinition().name())
                        .collect(Collectors.toSet())
        );
    }
}
