package br.com.mcpfarma.produto;

import br.com.mcpfarma.config.PostgresTestConfiguration;
import br.com.mcpfarma.produto.dto.ProdutoDivulgavelDTO;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NON_TEST)
@ActiveProfiles("test")
@Import({ProdutoConsultaService.class, PostgresTestConfiguration.class})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Isolated
class ProdutoBuscaPorNomeTest {

    @Autowired
    private ProdutoConsultaService service;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeAll
    static void verificarBancoMigrado(@Autowired JdbcTemplate jdbc, @Autowired Flyway flyway) {
        assertThat(jdbc.queryForObject("select current_database()", String.class))
                .isEqualTo("mcp_farma_test");
        assertThat(jdbc.queryForObject("show server_version_num", Integer.class))
                .isBetween(160000, 169999);
        assertThat(flyway.info().applied())
                .anySatisfy(migration -> {
                    assertThat(migration.getScript()).isEqualTo("V1__initial_schema.sql");
                    assertThat(migration.getState().isApplied()).isTrue();
                });
        flyway.validate();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Redoxon MCP Teste", "xon MCP", "  rEdOxOn McP tEsTe  "})
    void deveBuscarPorNomeCompletoOuParcialIgnorandoMaiusculas(String nome) {
        inserir("mcp-busca-ativo", "Redoxon MCP Teste", true, true);
        inserir("mcp-busca-inativo", "Redoxon MCP Teste", false, true);
        inserir("mcp-busca-bloqueado", "Redoxon MCP Teste", true, false);

        assertThat(service.buscarPublicaveisPorNome(nome))
                .containsExactly(new ProdutoDivulgavelDTO(null, "Redoxon MCP Teste", "Caixa"));
    }

    @Test
    void deveRetornarListaVaziaQuandoNaoHouverCorrespondenciaPublicavel() {
        inserir("mcp-busca-bloqueado", "MCP Apenas Bloqueado", true, false);
        inserir("mcp-busca-inativo", "MCP Apenas Bloqueado", false, true);

        assertThat(service.buscarPublicaveisPorNome("MCP Apenas Bloqueado")).isEmpty();
        assertThat(service.buscarPublicaveisPorNome("MCP Produto Inexistente")).isEmpty();
    }

    @Test
    void deveTratarCaracteresCuringaComoParteLiteralDoNome() {
        inserir("mcp-busca-literal", "MCP 100%_Teste", true, true);
        inserir("mcp-busca-outro", "MCP 100XXTeste", true, true);

        assertThat(service.buscarPublicaveisPorNome("%_"))
                .extracting(produto -> produto.nome())
                .containsExactly("MCP 100%_Teste");
    }

    @Test
    void deveLimitarConsultaAosPrimeirosVinteProdutosEmOrdemDeNome() {
        for (int numero = 24; numero >= 0; numero--) {
            inserir("mcp-busca-limite-" + numero, "MCP Busca Limite %02d".formatted(numero), true, true);
        }

        assertThat(service.buscarPublicaveisPorNome("MCP Busca Limite"))
                .hasSize(20)
                .extracting(produto -> produto.nome())
                .isSorted()
                .startsWith("MCP Busca Limite 00")
                .endsWith("MCP Busca Limite 19");
    }

    private void inserir(String codigo, String nome, boolean ativo, boolean publicavel) {
        jdbc.update("""
                INSERT INTO produto (codigo_interno, nome, apresentacao, ativo, publicavel)
                VALUES (?, ?, ?, ?, ?)
                """, codigo, nome, "Caixa", ativo, publicavel);
    }
}
