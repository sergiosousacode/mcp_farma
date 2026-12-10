
package br.com.mcpfarma.mcp;

import br.com.mcpfarma.produto.ProdutoConsultaService;
import br.com.mcpfarma.produto.dto.ProdutoDivulgavelDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProdutoMcpToolsTest {

    private final ProdutoConsultaService service =
            mock(ProdutoConsultaService.class);

    private final ProdutoMcpTools tools =
            new ProdutoMcpTools(service);

    @Test
    void deveConsultarSomenteProdutoPublicavel() {
        String ean = "7891234567895";

        var produto = new ProdutoDivulgavelDTO(
                ean,
                "Produto Teste",
                "Caixa"
        );

        when(service.buscarPublicavelPorEan(ean))
                .thenReturn(Optional.of(produto));

        ProdutoDivulgavelDTO resultado = tools.consultarProdutoPorEan(ean);

        assertEquals(produto, resultado);

        verify(service).buscarPublicavelPorEan(ean);
        verify(service, never()).buscarPorEan(anyString());
    }

    @Test
    void deveRetornarNuloQuandoProdutoNaoForPublicavel() {
        String ean = "7891234567895";

        when(service.buscarPublicavelPorEan(ean))
                .thenReturn(Optional.empty());

        ProdutoDivulgavelDTO resultado = tools.consultarProdutoPorEan(ean);

        assertNull(resultado);

        verify(service).buscarPublicavelPorEan(ean);
    }

    @Test
    void deveSerializarSomenteCamposDivulgaveisNoCallbackPorEan() throws Exception {
        String ean = "7891234567895";
        when(service.buscarPublicavelPorEan(ean))
                .thenReturn(Optional.of(new ProdutoDivulgavelDTO(ean, "Produto Teste", "Caixa")));
        var callback = Arrays.stream(new McpToolsConfig().produtoToolCallbackProvider(tools).getToolCallbacks())
                .filter(tool -> tool.getToolDefinition().name().equals("consultar_produto_por_ean"))
                .findFirst()
                .orElseThrow();

        var json = new ObjectMapper();
        assertEquals(json.readTree("""
                {"ean":"7891234567895","nome":"Produto Teste","apresentacao":"Caixa"}
                """), json.readTree(callback.call("""
                {"ean":"7891234567895"}
                """)));
    }
}
