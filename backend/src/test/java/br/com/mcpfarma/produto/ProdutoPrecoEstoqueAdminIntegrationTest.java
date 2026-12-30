package br.com.mcpfarma.produto;

import br.com.mcpfarma.config.PostgresTestConfiguration;
import br.com.mcpfarma.importacao.ProdutoImportacaoService;
import br.com.mcpfarma.mcp.ProdutoMcpTools;
import br.com.mcpfarma.produto.dto.EstoqueAdminDTO;
import br.com.mcpfarma.produto.dto.PrecoAdminDTO;
import br.com.mcpfarma.produto.dto.PrecoAdminPaginaDTO;
import br.com.mcpfarma.produto.dto.ProdutoAdminDTO;
import br.com.mcpfarma.produto.dto.ProdutoDivulgavelDTO;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Isolated
class ProdutoPrecoEstoqueAdminIntegrationTest {

    private static final String PRODUTO = "/api/v1/admin/produtos/{id}";
    private static final String PRECO = PRODUTO + "/preco";
    private static final String HISTORICO = PRODUTO + "/precos";
    private static final String ESTOQUE = PRODUTO + "/estoque";
    private static final String IMPORTACOES = "/api/v1/importacoes";
    private static final String EAN = "7891234567895";

    @MockitoBean(enforceOverride = true)
    private UserDetailsService userDetailsService;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private ProdutoMcpTools mcp;

    @Autowired
    private PlatformTransactionManager transacoes;

    @Autowired
    private ProdutoImportacaoService produtoImportacao;

    @BeforeEach
    void limparDados() {
        jdbc.update("DELETE FROM importacao_erro");
        jdbc.update("DELETE FROM importacao");
        jdbc.update("DELETE FROM preco");
        jdbc.update("DELETE FROM estoque");
        jdbc.update("DELETE FROM produto");
    }

    @Test
    void distingueProdutoInexistenteDeProdutoSemPrecoOuEstoque() throws Exception {
        long id = inserirProduto(true);
        long ausente = id + 1;
        admin(get(PRECO, id)).andExpect(status().isNotFound());
        admin(get(ESTOQUE, id)).andExpect(status().isNotFound());
        admin(get(HISTORICO, id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.items", hasSize(0)));

        admin(get(PRECO, ausente)).andExpect(status().isNotFound());
        admin(get(HISTORICO, ausente)).andExpect(status().isNotFound());
        admin(get(ESTOQUE, ausente)).andExpect(status().isNotFound());
        admin(putJson(PRECO, ausente, "{\"valor\":1}")).andExpect(status().isNotFound());
        admin(putJson(ESTOQUE, ausente, "{\"quantidade\":1}")).andExpect(status().isNotFound());
    }

    @Test
    void paginaHistoricoPorDataDecrescenteEDesempataPorId() throws Exception {
        long id = inserirProduto(true);
        long primeiro = inserirPreco(id, "10.00", "2025-07-02T10:00:00Z");
        long segundo = inserirPreco(id, "20.00", "2025-07-02T10:00:00Z");
        long maisAntigo = inserirPreco(id, "30.00", "2025-07-01T10:00:00Z");

        admin(get(PRECO, id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(segundo))
                .andExpect(jsonPath("$.valor").value(20.00))
                .andExpect(jsonPath("$.registradoEm").isString());
        admin(get(HISTORICO, id).param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].id").value(segundo))
                .andExpect(jsonPath("$.items[1].id").value(primeiro));
        admin(get(HISTORICO, id).param("page", "1").param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(maisAntigo));
        admin(get(HISTORICO, id).param("page", "2").param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items", hasSize(0)));
        admin(get(HISTORICO, id).param("size", "100")).andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aplicaLimitesDeduplicacaoESaldoAbsolutoEmProdutosAtivosEInativos(boolean ativo) throws Exception {
        long id = inserirProduto(ativo);
        var cadastro = cadastro(id);

        var primeiro = atualizarPreco(id, "0");
        assertThat(primeiro.id()).isPositive();
        assertThat(primeiro.valor()).isEqualByComparingTo("0.00");
        assertThat(primeiro.registradoEm()).isNotNull();
        assertMesmoPreco(atualizarPreco(id, "0.00"), primeiro);
        var estoqueMaximo = atualizarEstoque(id, Integer.MAX_VALUE);
        assertThat(estoqueMaximo.produtoId()).isEqualTo(id);
        assertThat(estoqueMaximo.quantidade()).isEqualTo(Integer.MAX_VALUE);
        assertThat(estoqueMaximo.atualizadoEm()).isNotNull();
        assertMesmoPreco(precoVigente(id), primeiro);

        var maximo = atualizarPreco(id, "9999999999.99");
        assertThat(maximo.id()).isGreaterThan(primeiro.id());
        assertThat(maximo.valor()).isEqualByComparingTo("9999999999.99");
        assertThat(estoqueVigente(id)).isEqualTo(estoqueMaximo);
        var estoqueZero = atualizarEstoque(id, 0);
        assertThat(estoqueZero.quantidade()).isZero();
        assertThat(estoqueVigente(id)).isEqualTo(estoqueZero);
        assertThat(historico(id)).extracting(PrecoAdminDTO::id).containsExactly(maximo.id(), primeiro.id());
        assertThat(cadastro(id)).isEqualTo(cadastro);
    }

    @Test
    void diferenciaEstoqueLegadoNuloDeZeroEAtualizaDataPersistida() throws Exception {
        long id = inserirProduto(true);
        jdbc.update("INSERT INTO estoque VALUES (?, NULL, TIMESTAMPTZ '2000-01-01T00:00:00Z')", id);
        admin(get(ESTOQUE, id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.produtoId").value(id))
                .andExpect(jsonPath("$.quantidade").value(nullValue()))
                .andExpect(jsonPath("$.atualizadoEm").isString());
        var legado = estoqueVigente(id);
        var zerado = atualizarEstoque(id, 0);
        assertThat(zerado.quantidade()).isZero();
        assertThat(zerado.atualizadoEm().toInstant()).isAfter(legado.atualizadoEm().toInstant());
        assertThat(estoqueVigente(id)).isEqualTo(zerado);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"valor\":null}", "{\"valor\":-0.01}", "{\"valor\":0.001}",
            "{\"valor\":10000000000.00}", "{\"valor\":\"inválido\"}", "{"})
    void rejeitaPrecoInvalidoSemAlterarDados(String corpo) throws Exception {
        long id = inserirProduto(true);
        var vigente = atualizarPreco(id, "17.20");
        erroControlado(putJson(PRECO, id, corpo));
        assertMesmoPreco(precoVigente(id), vigente);
        assertThat(historico(id)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"quantidade\":null}", "{\"quantidade\":-1}", "{\"quantidade\":3.5}",
            "{\"quantidade\":3.0}", "{\"quantidade\":\"3\"}", "{\"quantidade\":true}",
            "{\"quantidade\":2147483648}", "{\"quantidade\":9999999999999999999999}", "{"})
    void rejeitaEstoqueInvalidoSemAlterarSaldo(String corpo) throws Exception {
        long id = inserirProduto(true);
        var vigente = atualizarEstoque(id, 23);
        erroControlado(putJson(ESTOQUE, id, corpo));
        assertThat(estoqueVigente(id)).isEqualTo(vigente);
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "page,x", "page,2147483647", "size,0", "size,101", "size,1.5"})
    void rejeitaPaginacaoInvalida(String parametro, String valor) throws Exception {
        long id = inserirProduto(true);
        admin(get(HISTORICO, id).param(parametro, valor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.parametro").value(parametro));
    }

    @ParameterizedTest
    @CsvSource({"GET,preco", "GET,precos", "PUT,preco", "GET,estoque", "PUT,estoque"})
    void protegeAsCincoRotasEAceitaSomenteIdPositivo(String verbo, String sufixo) throws Exception {
        String rota = PRODUTO + "/" + sufixo;
        var metodo = HttpMethod.valueOf(verbo);
        String corpo = sufixo.equals("estoque") ? "{\"quantidade\":0}" : "{\"valor\":0}";
        mvc.perform(request(metodo, rota, 1).contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isUnauthorized());
        mvc.perform(request(metodo, rota, 1).with(user("operador").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isForbidden());
        for (String id : List.of("0", "abc")) {
            admin(request(metodo, rota, id).contentType(MediaType.APPLICATION_JSON).content(corpo))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.parametro").value("id"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"20.00", "30.00"})
    void serializaRestComPrecosIguaisEDistintos(String segundoValor) throws Exception {
        long id = inserirProduto(true);
        var cadastro = cadastro(id);
        var estoque = atualizarEstoque(id, 16);
        long anterior = inserirPreco(id, "10.00", "2090-01-01T00:00:00Z");
        var respostas = concorrerComPrimeiraEmTransacao(
                () -> putPreco(id, "20.0"),
                () -> putPreco(id, segundoValor));
        var primeiro = ler(respostas.getFirst(), PrecoAdminDTO.class);
        var segundo = ler(respostas.getLast(), PrecoAdminDTO.class);

        assertThat(primeiro.id()).isGreaterThan(anterior);
        assertThat(primeiro.registradoEm().toInstant()).isEqualTo(OffsetDateTime.parse("2090-01-01T00:00:00Z").toInstant());
        assertMesmoPreco(precoVigente(id), segundo);
        if (segundoValor.equals("20.00")) {
            assertMesmoPreco(segundo, primeiro);
            assertThat(historico(id)).extracting(PrecoAdminDTO::id).containsExactly(primeiro.id(), anterior);
        } else {
            assertThat(segundo.id()).isGreaterThan(primeiro.id());
            assertThat(segundo.registradoEm().toInstant()).isEqualTo(primeiro.registradoEm().toInstant());
            assertThat(historico(id)).extracting(PrecoAdminDTO::id).containsExactly(segundo.id(), primeiro.id(), anterior);
        }
        assertThat(estoqueVigente(id)).isEqualTo(estoque);
        assertThat(cadastro(id)).isEqualTo(cadastro);
    }

    @Test
    void serializaDoisPutsQuandoEstoqueAindaNaoExiste() throws Exception {
        long id = inserirProduto(true);
        var preco = atualizarPreco(id, "13.00");
        var cadastro = cadastro(id);
        var respostas = concorrerComPrimeiraEmTransacao(
                () -> putEstoque(id, 7),
                () -> putEstoque(id, 3));

        var primeiro = ler(respostas.getFirst(), EstoqueAdminDTO.class);
        var segundo = ler(respostas.getLast(), EstoqueAdminDTO.class);
        assertThat(primeiro.quantidade()).isEqualTo(7);
        assertThat(segundo.quantidade()).isEqualTo(3);
        assertThat(segundo.atualizadoEm().toInstant()).isAfterOrEqualTo(primeiro.atualizadoEm().toInstant());
        assertThat(estoqueVigente(id)).isEqualTo(segundo);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM estoque WHERE produto_id = ?", Long.class, id)).isOne();
        assertThat(cadastro(id)).isEqualTo(cadastro);
        assertMesmoPreco(precoVigente(id), preco);
        assertThat(historico(id)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"20.00", "31.10"})
    void serializaCsvComRestEPreservaContratos(String precoCsv) throws Exception {
        long id = inserirProduto(true);
        var cadastro = cadastro(id);
        var inicial = atualizarPreco(id, "10.00");
        var respostas = concorrerComPrimeiraEmTransacao(
                () -> {
                    putEstoque(id, 15);
                    return putPreco(id, "20.00");
                },
                () -> importar("concorrente.csv", "%s,Produto,Caixa,%s,4\n".formatted(EAN, precoCsv))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.atualizados").value(1))
                        .andExpect(jsonPath("$.rejeitados").value(0))
                        .andReturn());

        var rest = ler(respostas.getFirst(), PrecoAdminDTO.class);
        var vigente = precoVigente(id);
        assertThat(vigente.valor()).isEqualByComparingTo(precoCsv);
        assertThat(vigente.registradoEm().toInstant()).isAfterOrEqualTo(rest.registradoEm().toInstant());
        if (precoCsv.equals("20.00")) {
            assertMesmoPreco(vigente, rest);
            assertThat(historico(id)).extracting(PrecoAdminDTO::id).containsExactly(rest.id(), inicial.id());
        } else {
            assertThat(vigente.id()).isGreaterThan(rest.id());
            assertThat(historico(id)).extracting(PrecoAdminDTO::id).containsExactly(vigente.id(), rest.id(), inicial.id());
        }
        assertThat(estoqueVigente(id).quantidade()).isEqualTo(4);
        assertThat(cadastro(id)).isEqualTo(cadastro);

        admin(get("/api/v1/produtos/ean/{ean}/disponibilidade", EAN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.precoAtual").value(Double.parseDouble(precoCsv)))
                .andExpect(jsonPath("$.estoqueDisponivel").value(4));
        var divulgavel = new ProdutoDivulgavelDTO(EAN, "Produto", "Caixa");
        assertThat(mcp.consultarProdutoPorEan(EAN)).isEqualTo(divulgavel);
        assertThat(mcp.buscarProdutosPorNome("Produto")).containsExactly(divulgavel);
    }

    @Test
    void csvAtualizaProdutoDeEanIneditoCadastradoPrimeiroPeloRest() throws Exception {
        var respostas = concorrerComPrimeiraEmTransacao(
                () -> cadastrarRest().andExpect(status().isCreated()).andReturn(),
                this::importarLoteEmDisputa);

        var vencedor = ler(respostas.getFirst(), ProdutoAdminDTO.class);
        assertThat(cadastro(vencedor.id())).usingRecursiveComparison().ignoringFields("nome").isEqualTo(vencedor);
        assertLoteEmDisputaConcluido(vencedor.id());
        assertThat(historico(vencedor.id())).hasSize(1);
    }

    @Test
    void restMantemConflito409QuandoCsvCadastraEanIneditoPrimeiro() throws Exception {
        var respostas = concorrerComPrimeiraEmTransacao(
                this::cadastrarLinhaCsv,
                () -> cadastrarRest().andExpect(status().isConflict())
                        .andExpect(jsonPath("$.mensagem").value("EAN ou código interno já cadastrado.")).andReturn());

        var cadastrado = ler(respostas.getFirst(), ProdutoAdminDTO.class);
        assertThat(cadastro(cadastrado.id())).isEqualTo(cadastrado);
        assertThat(jdbc.queryForList("SELECT ean FROM produto", String.class)).containsExactly(EAN);
        assertThat(precoVigente(cadastrado.id()).valor()).isEqualByComparingTo("5.20");
        assertThat(historico(cadastrado.id())).hasSize(1);
        assertThat(estoqueVigente(cadastrado.id()).quantidade()).isEqualTo(2);
    }

    @Test
    void segundoCsvAtualizaMesmoProdutoEPreservaHistoricoELinhasDoLote() throws Exception {
        var respostas = concorrerComPrimeiraEmTransacao(this::cadastrarLinhaCsv, this::importarLoteEmDisputa);

        long id = ler(respostas.getFirst(), ProdutoAdminDTO.class).id();
        assertLoteEmDisputaConcluido(id);
        var historico = historico(id);
        assertThat(historico).extracting(PrecoAdminDTO::valor)
                .containsExactly(new BigDecimal("8.90"), new BigDecimal("5.20"));
        assertThat(historico.getFirst().registradoEm().toInstant())
                .isAfterOrEqualTo(historico.getLast().registradoEm().toInstant());
        assertMesmoPreco(precoVigente(id), historico.getFirst());
    }

    @Test
    void segundaTentativaReverteLinhaQuandoOutraRestricaoFalha() throws Exception {
        jdbc.execute("ALTER TABLE estoque ADD CONSTRAINT estoque_teste CHECK (quantidade <> 77)");
        try {
            var respostas = concorrerComPrimeiraEmTransacao(
                    () -> cadastrarRest().andExpect(status().isCreated()).andReturn(),
                    () -> {
                        assertFalhaDeIntegridade("falha-na-segunda-tentativa.csv", """
                                4006381333931,Confirmado,Caixa,4.50,7
                                %s,Revertido,Caixa,8.90,77
                                96385074,Linha seguinte,Caixa,1.00,1
                                """.formatted(EAN), "23514", "estoque_teste");
                        return assertHistoricoImportacao("falha-na-segunda-tentativa.csv", "IMPORTACAO_FALHOU", 1);
                    });
            var vencedor = ler(respostas.getFirst(), ProdutoAdminDTO.class);
            assertThat(cadastro(vencedor.id())).isEqualTo(vencedor);
            assertThat(jdbc.queryForList("SELECT ean FROM produto ORDER BY ean", String.class))
                    .containsExactly("4006381333931", EAN);
            admin(get(PRECO, vencedor.id())).andExpect(status().isNotFound());
            admin(get(ESTOQUE, vencedor.id())).andExpect(status().isNotFound());
            assertDisponibilidade("4006381333931", 4.50, 7);
        } finally {
            jdbc.execute("ALTER TABLE estoque DROP CONSTRAINT estoque_teste");
        }
    }

    @Test
    void unicidadeDeOutroCampoAindaInterrompeImportacao() throws Exception {
        inserirProduto(true);
        jdbc.execute("CREATE UNIQUE INDEX nome_importacao_teste ON produto (nome)");
        try {
            assertFalhaDeIntegridade("outro-conflito.csv", """
                    4006381333931,Confirmado,Caixa,4.50,7
                    96385074,Produto,Caixa,8.90,9
                    """, "23505", "nome_importacao_teste");
            assertHistoricoImportacao("outro-conflito.csv", "IMPORTACAO_FALHOU", 1);
            assertThat(jdbc.queryForList("SELECT ean FROM produto ORDER BY ean", String.class))
                    .containsExactly("4006381333931", EAN);
            assertDisponibilidade("4006381333931", 4.50, 7);
        } finally {
            jdbc.execute("DROP INDEX nome_importacao_teste");
        }
    }

    private ResultActions cadastrarRest() throws Exception {
        return admin(post("/api/v1/admin/produtos").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ean":"%s","nome":"Cadastro REST","apresentacao":"Caixa","fabricante":"Fabricante"}
                        """.formatted(EAN)));
    }

    private MvcResult cadastrarLinhaCsv() throws Exception {
        assertThat(produtoImportacao.salvar(EAN, "Primeiro CSV", "Caixa", new BigDecimal("5.20"), 2)).isTrue();
        long id = jdbc.queryForObject("SELECT id FROM produto WHERE ean = ?", Long.class, EAN);
        return admin(get(PRODUTO, id)).andExpect(status().isOk()).andReturn();
    }

    private MvcResult importarLoteEmDisputa() throws Exception {
        return importar("disputa-ean.csv", """
                4006381333931,Confirmado,Caixa,4.50,7
                %s,Em disputa,Caixa,8.90,9
                96385074,Linha seguinte,Caixa,1.00,1
                """.formatted(EAN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IMPORTACAO_CONCLUIDA"))
                .andExpect(jsonPath("$.totalLinhas").value(3))
                .andExpect(jsonPath("$.cadastrados").value(2))
                .andExpect(jsonPath("$.atualizados").value(1))
                .andExpect(jsonPath("$.rejeitados").value(0)).andReturn();
    }

    private void assertLoteEmDisputaConcluido(long id) throws Exception {
        assertThat(jdbc.queryForList("SELECT ean FROM produto ORDER BY ean", String.class))
                .containsExactly("4006381333931", EAN, "96385074");
        assertThat(cadastro(id).nome()).isEqualTo("Em disputa");
        assertDisponibilidade("4006381333931", 4.50, 7);
        assertDisponibilidade(EAN, 8.90, 9);
        assertDisponibilidade("96385074", 1.00, 1);
        assertHistoricoImportacao("disputa-ean.csv", "IMPORTACAO_CONCLUIDA", 3);
    }

    private void assertDisponibilidade(String ean, double preco, int quantidade) throws Exception {
        admin(get("/api/v1/produtos/ean/{ean}/disponibilidade", ean))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precoAtual").value(preco))
                .andExpect(jsonPath("$.estoqueDisponivel").value(quantidade));
    }

    private MvcResult assertHistoricoImportacao(String arquivo, String estado, int importadas) throws Exception {
        return admin(get(IMPORTACOES)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nomeArquivo").value(arquivo))
                .andExpect(jsonPath("$[0].status").value(estado))
                .andExpect(jsonPath("$[0].totalLinhas").value(importadas))
                .andExpect(jsonPath("$[0].importadas").value(importadas))
                .andExpect(jsonPath("$[0].rejeitadas").value(0)).andReturn();
    }

    private void assertFalhaDeIntegridade(String arquivo, String linhas, String estadoSql, String restricao) {
        var falha = assertThrows(ServletException.class, () -> importar(arquivo, linhas));
        assertThat(falha.getCause()).isInstanceOfSatisfying(DataIntegrityViolationException.class,
                erro -> assertThat(erro.getMostSpecificCause()).isInstanceOfSatisfying(PSQLException.class, sql -> {
                    assertThat(sql.getSQLState()).isEqualTo(estadoSql);
                    assertThat(sql.getServerErrorMessage()).isNotNull();
                    assertThat(sql.getServerErrorMessage().getConstraint()).isEqualTo(restricao);
                }));
    }

    private long inserirProduto(boolean ativo) {
        return jdbc.queryForObject("""
                INSERT INTO produto (codigo_interno, ean, nome, apresentacao, fabricante, ativo, publicavel)
                VALUES ('INTERNO', ?, 'Produto', 'Caixa', 'Fabricante', ?, true)
                RETURNING id
                """, Long.class, EAN, ativo);
    }

    private long inserirPreco(long id, String valor, String data) {
        return jdbc.queryForObject("""
                INSERT INTO preco (produto_id, valor, registrado_em) VALUES (?, ?, ?)
                RETURNING id
                """, Long.class, id, new BigDecimal(valor), OffsetDateTime.parse(data));
    }

    private ResultActions admin(AbstractMockHttpServletRequestBuilder<?> requisicao) throws Exception {
        return mvc.perform(requisicao.with(user("admin").roles("ADMIN")));
    }

    private static MockHttpServletRequestBuilder putJson(String rota, long id, String corpo) {
        return put(rota, id).contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    private void erroControlado(MockHttpServletRequestBuilder requisicao) throws Exception {
        admin(requisicao).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").isString())
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    private <T> T ler(MvcResult resultado, Class<T> tipo) {
        return json.readValue(resultado.getResponse().getContentAsByteArray(), tipo);
    }

    private ProdutoAdminDTO cadastro(long id) throws Exception {
        return ler(admin(get(PRODUTO, id)).andExpect(status().isOk()).andReturn(), ProdutoAdminDTO.class);
    }

    private MvcResult putPreco(long id, String valor) throws Exception {
        return admin(putJson(PRECO, id, "{\"valor\":" + valor + "}")).andExpect(status().isOk()).andReturn();
    }

    private PrecoAdminDTO atualizarPreco(long id, String valor) throws Exception {
        return ler(putPreco(id, valor), PrecoAdminDTO.class);
    }

    private PrecoAdminDTO precoVigente(long id) throws Exception {
        return ler(admin(get(PRECO, id)).andExpect(status().isOk()).andReturn(), PrecoAdminDTO.class);
    }

    private List<PrecoAdminDTO> historico(long id) throws Exception {
        return ler(admin(get(HISTORICO, id)).andExpect(status().isOk()).andReturn(), PrecoAdminPaginaDTO.class).items();
    }

    private static void assertMesmoPreco(PrecoAdminDTO atual, PrecoAdminDTO esperado) {
        assertThat(atual.id()).isEqualTo(esperado.id());
        assertThat(atual.valor()).isEqualByComparingTo(esperado.valor());
        assertThat(atual.registradoEm().toInstant()).isEqualTo(esperado.registradoEm().toInstant());
    }

    private MvcResult putEstoque(long id, int quantidade) throws Exception {
        return admin(putJson(ESTOQUE, id, "{\"quantidade\":" + quantidade + "}")).andExpect(status().isOk()).andReturn();
    }

    private EstoqueAdminDTO atualizarEstoque(long id, int quantidade) throws Exception {
        return ler(putEstoque(id, quantidade), EstoqueAdminDTO.class);
    }

    private EstoqueAdminDTO estoqueVigente(long id) throws Exception {
        return ler(admin(get(ESTOQUE, id)).andExpect(status().isOk()).andReturn(), EstoqueAdminDTO.class);
    }

    private ResultActions importar(String nome, String linhas) throws Exception {
        String csv = "ean,nome,apresentacao,preco,estoque\n" + linhas;
        var arquivo = new MockMultipartFile("arquivo", nome, "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        return admin(multipart(IMPORTACOES).file(arquivo));
    }

    private List<MvcResult> concorrerComPrimeiraEmTransacao(
            Callable<MvcResult> primeira, Callable<MvcResult> segunda) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            var transacao = transacoes.getTransaction(new DefaultTransactionDefinition());
            MvcResult primeiroResultado;
            Future<MvcResult> segundoResultado;
            try {
                primeiroResultado = primeira.call();
                segundoResultado = executor.submit(segunda);
                aguardarBloqueio(segundoResultado);
                transacoes.commit(transacao);
            } finally {
                if (!transacao.isCompleted()) {
                    transacoes.rollback(transacao);
                }
            }
            return List.of(primeiroResultado, segundoResultado.get(15, TimeUnit.SECONDS));
        }
    }

    private void aguardarBloqueio(Future<MvcResult> segunda) throws Exception {
        // Confirma a espera no PostgreSQL antes de confirmar a primeira transação.
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < limite) {
            boolean esperando = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM pg_locks
                        WHERE NOT granted AND pg_backend_pid() = ANY (pg_blocking_pids(pid))
                    )
                    """, Boolean.class));
            if (esperando) {
                return;
            }
            if (segunda.isDone()) {
                segunda.get();
                break;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("A segunda requisição não aguardou o bloqueio da primeira transação.");
    }
}
