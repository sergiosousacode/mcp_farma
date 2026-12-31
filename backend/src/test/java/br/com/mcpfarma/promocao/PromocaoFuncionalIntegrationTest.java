package br.com.mcpfarma.promocao;

import br.com.mcpfarma.config.PostgresTestConfiguration;
import br.com.mcpfarma.importacao.ProdutoImportacaoService;
import br.com.mcpfarma.mcp.ProdutoMcpTools;
import br.com.mcpfarma.produto.dto.ProdutoDivulgavelDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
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
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Isolated
class PromocaoFuncionalIntegrationTest {

    private static final String PRODUTO = "/api/v1/admin/produtos/{id}";
    private static final String COLECAO = PRODUTO + "/promocoes";
    private static final String PROMOCAO = COLECAO + "/{promocaoId}";
    private static final String ESTADO = PROMOCAO + "/estado";
    private static final String PRECO = PRODUTO + "/preco";
    private static final String EAN = "7891234567895";
    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2030-01-01T09:00:00-03:00");
    private static final OffsetDateTime FIM = INICIO.plusHours(1);

    @MockitoBean(enforceOverride = true)
    private UserDetailsService usuarios;
    @MockitoBean(name = "promocaoClock", enforceOverride = true)
    private Clock clock;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transacoes;
    @Autowired
    private PrecoEfetivoService precoEfetivo;
    @Autowired
    private ProdutoImportacaoService linhaCsv;
    @Autowired
    private ProdutoMcpTools mcp;

    private long produto;

    @BeforeEach
    void prepararProduto() {
        jdbc.execute("TRUNCATE importacao_erro, importacao, promocao, preco, estoque, produto");
        avancarPara(INICIO.minusHours(1));
        produto = inserirProduto("PRINCIPAL", EAN);
        inserirPreco(produto, "20.00", INICIO.minusDays(1));
    }

    @ParameterizedTest
    @CsvSource({"GET,''", "POST,''", "GET,/1", "PUT,/1", "PUT,/1/estado"})
    void protegeTodasAsRotasEValidaIdDoProduto(String verbo, String sufixo) throws Exception {
        var metodo = HttpMethod.valueOf(verbo);
        String rota = COLECAO + sufixo;
        String corpo = dados("8", INICIO, FIM);
        mvc.perform(json(request(metodo, rota, produto), corpo)).andExpect(status().isUnauthorized());
        mvc.perform(json(request(metodo, rota, produto), corpo).with(user("operador").roles("USER")))
                .andExpect(status().isForbidden());
        erro(admin(json(request(metodo, rota, "abc"), corpo)), 400, "PARAMETRO_INVALIDO");
        erro(admin(json(request(metodo, rota, 0), corpo)), 400, "PARAMETRO_INVALIDO");
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "page,x", "page,2147483647", "size,0", "size,101", "size,1.5"})
    void rejeitaPaginacaoInvalida(String parametro, String valor) throws Exception {
        erro(admin(get(COLECAO, produto).param(parametro, valor)), 400, "PARAMETRO_INVALIDO");
    }

    @Test
    void paginaPorInicioEIdIncluindoInativasEExcluindoOutrosProdutos() throws Exception {
        admin(get(COLECAO, produto)).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.items", hasSize(0)));
        long antiga = cadastrar("8", INICIO, FIM).id();
        long recente = cadastrar("9", FIM, FIM.plusHours(1)).id();
        long inativa = ler(admin(json(post(COLECAO, produto),
                dados("7", FIM, FIM.plusHours(1)).replace("}", ",\"ativa\":false}")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.ativa").value(false)).andReturn()).id();
        long outro = inserirProduto("OUTRO", null);
        inserirPreco(outro, "20", INICIO);
        admin(json(post(COLECAO, outro), dados("7", FIM, FIM.plusHours(1)))).andExpect(status().isCreated());

        admin(get(COLECAO, produto).param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].id").value(inativa))
                .andExpect(jsonPath("$.items[1].id").value(recente));
        admin(get(COLECAO, produto).param("page", "1").param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(antiga));
        admin(get(COLECAO, produto).param("page", "2").param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void diferenciaProdutoAusenteEPromocaoForaDoProduto() throws Exception {
        long id = cadastrar("8", INICIO, FIM).id();
        long outro = inserirProduto("OUTRO", null);
        long ausente = Long.MAX_VALUE;
        String corpo = dados("8", INICIO, FIM);
        erro(admin(get(COLECAO, ausente)), 404, "PRODUTO_NAO_ENCONTRADO");
        erro(admin(json(post(COLECAO, ausente), corpo)), 404, "PRODUTO_NAO_ENCONTRADO");
        erro(admin(get(PROMOCAO, ausente, id)), 404, "PROMOCAO_NAO_ENCONTRADA");
        erro(admin(json(put(PROMOCAO, ausente, id), corpo)), 404, "PRODUTO_NAO_ENCONTRADO");
        erro(admin(estado(ausente, id, "false")), 404, "PRODUTO_NAO_ENCONTRADO");
        erro(admin(get(PROMOCAO, outro, id)), 404, "PROMOCAO_NAO_ENCONTRADA");
        erro(admin(json(put(PROMOCAO, outro, id), corpo)), 404, "PROMOCAO_NAO_ENCONTRADA");
        erro(admin(estado(outro, id, "false")), 404, "PROMOCAO_NAO_ENCONTRADA");
        erro(admin(get(PROMOCAO, produto, "abc")), 400, "PARAMETRO_INVALIDO");
        erro(admin(json(put(PROMOCAO, produto, 0), corpo)), 400, "PARAMETRO_INVALIDO");
        erro(admin(estado(produto, -1, "false")), 400, "PARAMETRO_INVALIDO");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "-0.01", "0.001", "10000000000", "\"8\"", "true"})
    void rejeitaPrecoPromocionalInvalidoNoCadastroENaEdicao(String valor) throws Exception {
        PromocaoDTO anterior = cadastrar("8", INICIO, FIM);
        String corpo = dados(valor, FIM, FIM.plusHours(1));
        erro(admin(json(post(COLECAO, produto), corpo)), 400, "ENTRADA_INVALIDA");
        erro(admin(json(put(PROMOCAO, produto, anterior.id()), corpo)), 400, "ENTRADA_INVALIDA");
        assertPromocaoPersistida(anterior);
        assertThat(contarPromocoes()).isOne();
    }

    @Test
    void validaCorpoFusoIntervaloEEstado() throws Exception {
        var anterior = cadastrar("8", INICIO, FIM);
        for (String corpo : new String[]{"{", "{}", dados("8", INICIO, INICIO),
                dados("8", FIM, INICIO),
                dados("8", INICIO, FIM).replace("-03:00", ""),
                dados("8", INICIO, FIM).replace("09:00:00", "09:00")}) {
            erro(admin(json(post(COLECAO, produto), corpo)), 400, "ENTRADA_INVALIDA");
        }
        for (String corpo : new String[]{"{}", "{\"ativa\":null}", "{\"ativa\":\"false\"}"}) {
            erro(admin(json(put(ESTADO, produto, anterior.id()), corpo)), 400, "ENTRADA_INVALIDA");
        }
        assertPromocaoPersistida(anterior);
        assertThat(contarPromocoes()).isOne();
    }

    @Test
    void exigePrecoBaseExistenteEEstritamenteSuperior() throws Exception {
        long semPreco = inserirProduto("SEM-PRECO", null);
        erro(admin(json(post(COLECAO, semPreco), dados("8", INICIO, FIM))), 409, "PRECO_BASE_INELEGIVEL");
        erro(admin(json(post(COLECAO, produto), dados("20", INICIO, FIM))), 409, "PRECO_BASE_INELEGIVEL");
        erro(admin(json(post(COLECAO, produto), dados("21", INICIO, FIM))), 409, "PRECO_BASE_INELEGIVEL");
        var anterior = cadastrar("0", INICIO, FIM);
        erro(admin(json(put(PROMOCAO, produto, anterior.id()), dados("20", INICIO, FIM))),
                409, "PRECO_BASE_INELEGIVEL");
        assertPromocaoPersistida(anterior);
    }

    @Test
    void editaAntesEDepoisDoInicioERejeitaMudancasEmPromocaoEncerrada() throws Exception {
        var anterior = cadastrar("8", INICIO, FIM);
        var editada = ler(admin(json(put(PROMOCAO, produto, anterior.id()), dados("7", INICIO.minusMinutes(5), FIM)))
                .andExpect(status().isOk()).andReturn());
        assertThat(editada.inicio().toInstant()).isEqualTo(INICIO.minusMinutes(5).toInstant());
        assertThat(editada.precoPromocional()).isEqualByComparingTo("7");
        assertThat(editada.ativa()).isTrue();

        avancarPara(editada.inicio());
        erro(admin(json(put(PROMOCAO, produto, editada.id()), dados("6", INICIO, FIM))), 409, "INICIO_IMUTAVEL");
        assertPromocaoPersistida(editada);
        var prorrogada = ler(admin(json(put(PROMOCAO, produto, editada.id()),
                dados("6", editada.inicio(), FIM.plusHours(1)))).andExpect(status().isOk()).andReturn());
        assertPromocaoPersistida(prorrogada);
        assertThat(prorrogada.fim().toInstant()).isEqualTo(FIM.plusHours(1).toInstant());
        assertThat(prorrogada.precoPromocional()).isEqualByComparingTo("6");

        avancarPara(prorrogada.fim());
        erro(admin(json(put(PROMOCAO, produto, editada.id()),
                dados("6", editada.inicio(), FIM.plusHours(2)))), 409, "FIM_NAO_FUTURO");
        erro(admin(json(post(COLECAO, produto), dados("7", FIM, prorrogada.fim()))), 409, "FIM_NAO_FUTURO");
        admin(estado(produto, editada.id(), "false")).andExpect(status().isOk());
        erro(admin(estado(produto, editada.id(), "true")), 409, "FIM_NAO_FUTURO");
        assertThat(buscar(editada.id()).ativa()).isFalse();
    }

    @Test
    void rejeitaSobreposicaoEmCadastroEdicaoEReativacao() throws Exception {
        var primeira = cadastrar("8", INICIO, FIM);
        var adjacente = cadastrar("9", FIM, FIM.plusHours(1));
        String sobreposta = dados("7", INICIO.plusMinutes(1), FIM.plusMinutes(1));
        erro(admin(json(post(COLECAO, produto), sobreposta)), 409, "PERIODO_SOBREPOSTO");
        erro(admin(json(put(PROMOCAO, produto, adjacente.id()), sobreposta)), 409, "PERIODO_SOBREPOSTO");
        assertPromocaoPersistida(adjacente);

        avancarPara(INICIO);
        admin(estado(produto, primeira.id(), "false")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ativa").value(false));
        assertPreco("20", "20", null);
        var substituta = cadastrar("7", INICIO, FIM);
        erro(admin(estado(produto, primeira.id(), "true")), 409, "PERIODO_SOBREPOSTO");
        assertThat(buscar(primeira.id()).ativa()).isFalse();
        assertPreco("20", "7", substituta.id());
        admin(estado(produto, substituta.id(), "false")).andExpect(status().isOk());
        admin(estado(produto, primeira.id(), "true")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ativa").value(true));
        assertPreco("20", "8", primeira.id());
    }

    @Test
    void aplicaVigenciaSemiabertaEmMicrossegundosComPeriodosAdjacentes() throws Exception {
        long primeira = cadastrar("8", INICIO.plusNanos(999), FIM.plusNanos(999)).id();
        long segunda = cadastrar("9", FIM, FIM.plusHours(1)).id();
        avancarPara(INICIO.minus(1, ChronoUnit.MICROS));
        assertPreco("20", "20", null);
        avancarPara(INICIO);
        assertPreco("20", "8", primeira);
        avancarPara(FIM.minus(1, ChronoUnit.MICROS));
        assertPreco("20", "8", primeira);
        avancarPara(FIM);
        assertPreco("20", "9", segunda);
        avancarPara(FIM.plusHours(1));
        assertPreco("20", "20", null);
    }

    @Test
    void distingueAusenciaDeProdutoPrecoBaseNuloEProdutoInativo() throws Exception {
        long semPreco = inserirProduto("SEM-PRECO", null);
        assertThat(precoEfetivo.consultar(Long.MAX_VALUE)).isEmpty();
        assertThat(precoEfetivo.consultar(semPreco))
                .contains(new PrecoEfetivoService.Resultado(null, null, null));

        var promocao = cadastrar("8", INICIO, FIM);
        inserirPreco(produto, "23", INICIO);
        inserirPreco(produto, "21", INICIO);
        inserirPreco(produto, "99", INICIO.minusHours(1));
        avancarPara(INICIO);
        assertPreco("21", "8", promocao.id());
        jdbc.update("UPDATE produto SET ativo = false WHERE id = ?", produto);
        assertPreco("21", "21", null);
        jdbc.update("DELETE FROM preco WHERE produto_id = ?", produto);
        assertThat(precoEfetivo.consultar(produto))
                .contains(new PrecoEfetivoService.Resultado(null, null, null));
    }

    @Test
    void suspendeERestabeleceDescontoPreservandoRestCsvEMcp() throws Exception {
        var promocao = cadastrar("8", INICIO, FIM);
        avancarPara(INICIO);
        assertPreco("20", "8", promocao.id());

        atualizarBase("8");
        assertPreco("8", "8", null);
        importarCsv("7");
        assertPreco("7", "7", null);
        atualizarBase("25");
        assertPreco("25", "8", promocao.id());
        assertPromocaoPersistida(promocao);

        admin(get(PRECO, produto)).andExpect(status().isOk())
                .andExpect(jsonPath("$.valor").value(25))
                .andExpect(jsonPath("$.registradoEm").isString())
                .andExpect(jsonPath("$.precoEfetivo").doesNotExist());
        admin(get(PRODUTO + "/precos", produto)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.items[*].valor").value(contains(25.0, 7.0, 8.0, 20.0)));
        admin(get("/api/v1/produtos/ean/{ean}/disponibilidade", EAN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.precoAtual").value(25))
                .andExpect(jsonPath("$.estoqueDisponivel").value(4))
                .andExpect(jsonPath("$.promocaoAplicadaId").doesNotExist());
        var divulgavel = new ProdutoDivulgavelDTO(EAN, "Produto", "Caixa");
        assertThat(mcp.consultarProdutoPorEan(EAN)).isEqualTo(divulgavel);
        assertThat(mcp.buscarProdutosPorNome("Produto")).containsExactly(divulgavel);
    }

    @Test
    void serializaCadastrosSobrepostosComUmUnicoVencedor() throws Exception {
        concorrer(
                () -> cadastrar("8", INICIO, FIM),
                () -> erro(admin(json(post(COLECAO, produto), dados("7", INICIO, FIM))), 409, "PERIODO_SOBREPOSTO"));
        assertThat(contarPromocoes()).isOne();
        avancarPara(INICIO);
        var vigente = precoEfetivo.consultar(produto).orElseThrow();
        assertThat(vigente.precoEfetivo()).isEqualByComparingTo("8");
        assertThat(buscar(vigente.promocaoAplicadaId()).precoPromocional()).isEqualByComparingTo("8");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void serializaAlteracaoDePrecoAposCadastroDaPromocao(boolean csv) throws Exception {
        avancarPara(INICIO);
        concorrer(() -> cadastrar("8", INICIO, FIM), () -> csv ? importarCsv("7") : atualizarBase("7"));
        assertPreco("7", "7", null);
        assertThat(contarPromocoes()).isOne();
        var id = jdbc.queryForObject("SELECT id FROM promocao WHERE produto_id = ? AND ativa", Long.class, produto);
        atualizarBase("20");
        assertPreco("20", "8", id);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void revalidaPrecoBaseConfirmadoDepoisDeAguardarRestOuCsv(boolean csv) throws Exception {
        concorrer(() -> csv ? linhaCsv.salvar(EAN, "Produto", "Caixa", new BigDecimal("7"), 4) : atualizarBase("7"),
                () -> erro(admin(json(post(COLECAO, produto), dados("8", INICIO, FIM))),
                        409, "PRECO_BASE_INELEGIVEL"));
        assertThat(contarPromocoes()).isZero();
        assertPreco("7", "7", null);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void lePrecoEPromocaoConsistentesAntesEDepoisDeCommitOuRollback(boolean confirmar) throws Exception {
        var promocao = cadastrar("8", INICIO, FIM);
        avancarPara(INICIO);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var definicao = new DefaultTransactionDefinition();
            definicao.setIsolationLevel(Isolation.READ_COMMITTED.value());
            var transacao = transacoes.getTransaction(definicao);
            try {
                admin(json(put(PROMOCAO, produto, promocao.id()), dados("6", INICIO, FIM))).andExpect(status().isOk());
                atualizarBase("7");
                assertPreco("7", "6", promocao.id());
                executor.submit(() -> assertPreco("20", "8", promocao.id())).get(5, TimeUnit.SECONDS);
                if (confirmar) {
                    transacoes.commit(transacao);
                }
            } finally {
                if (!transacao.isCompleted()) {
                    transacoes.rollback(transacao);
                }
            }
        }
        assertPreco(confirmar ? "7" : "20", confirmar ? "6" : "8", promocao.id());
        assertThat(buscar(promocao.id()).precoPromocional()).isEqualByComparingTo(confirmar ? "6" : "8");
        admin(get(PRODUTO + "/precos", produto)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(confirmar ? 2 : 1));
    }

    private long inserirProduto(String codigo, String ean) {
        return jdbc.queryForObject("""
                INSERT INTO produto (codigo_interno, ean, nome, apresentacao, publicavel)
                VALUES (?, ?, 'Produto', 'Caixa', true) RETURNING id
                """, Long.class, codigo, ean);
    }

    private void inserirPreco(long id, String valor, OffsetDateTime registradoEm) {
        jdbc.update("INSERT INTO preco (produto_id, valor, registrado_em) VALUES (?, ?, ?)",
                id, new BigDecimal(valor), registradoEm);
    }

    private long contarPromocoes() {
        return jdbc.queryForObject("SELECT count(*) FROM promocao WHERE produto_id = ?", Long.class, produto);
    }

    private void avancarPara(OffsetDateTime instante) {
        when(clock.instant()).thenReturn(instante.toInstant());
        when(clock.getZone()).thenReturn(instante.getOffset());
    }

    private void assertPreco(String base, String efetivo, Long id) {
        var resultado = precoEfetivo.consultar(produto).orElseThrow();
        assertThat(resultado.precoBase()).isEqualByComparingTo(base);
        assertThat(resultado.precoEfetivo()).isEqualByComparingTo(efetivo);
        assertThat(resultado.promocaoAplicadaId()).isEqualTo(id);
    }

    private PromocaoDTO cadastrar(String valor, OffsetDateTime inicio, OffsetDateTime fim) throws Exception {
        var resultado = admin(json(post(COLECAO, produto), dados(valor, inicio, fim)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.produtoId").value(produto))
                .andExpect(jsonPath("$.precoPromocional").value(Double.parseDouble(valor)))
                .andExpect(jsonPath("$.inicio").isString())
                .andExpect(jsonPath("$.fim").isString())
                .andExpect(jsonPath("$.ativa").value(true));
        var promocao = ler(resultado.andReturn());
        resultado.andExpect(header().string("Location",
                "/api/v1/admin/produtos/%d/promocoes/%d".formatted(produto, promocao.id())));
        assertThat(promocao.inicio().toInstant()).isEqualTo(inicio.toInstant().truncatedTo(ChronoUnit.MICROS));
        assertThat(promocao.fim().toInstant()).isEqualTo(fim.toInstant().truncatedTo(ChronoUnit.MICROS));
        return promocao;
    }

    private void assertPromocaoPersistida(PromocaoDTO esperada) throws Exception {
        assertThat(buscar(esperada.id())).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(esperada);
    }

    private PromocaoDTO buscar(long id) throws Exception {
        return ler(admin(get(PROMOCAO, produto, id)).andExpect(status().isOk()).andReturn());
    }

    private PromocaoDTO ler(MvcResult resultado) {
        return json.readValue(resultado.getResponse().getContentAsByteArray(), PromocaoDTO.class);
    }

    private static String dados(String valor, OffsetDateTime inicio, OffsetDateTime fim) {
        return """
                {"precoPromocional":%s,"inicio":"%s","fim":"%s"}
                """.formatted(valor, inicio.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                fim.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)).strip();
    }

    private static MockHttpServletRequestBuilder estado(long produto, long id, String ativa) {
        return json(put(ESTADO, produto, id), "{\"ativa\":" + ativa + "}");
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requisicao, String corpo) {
        return requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    private ResultActions admin(AbstractMockHttpServletRequestBuilder<?> requisicao) throws Exception {
        return mvc.perform(requisicao.with(user("admin").roles("ADMIN")));
    }

    private static MvcResult erro(ResultActions resposta, int statusHttp, String codigo) throws Exception {
        return resposta.andExpect(status().is(statusHttp))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.codigo").value(codigo))
                .andExpect(jsonPath("$.mensagem").isNotEmpty())
                .andReturn();
    }

    private MvcResult atualizarBase(String valor) throws Exception {
        return admin(json(put(PRECO, produto), "{\"valor\":" + valor + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valor").value(Double.parseDouble(valor))).andReturn();
    }

    private MvcResult importarCsv(String valor) throws Exception {
        String csv = "ean,nome,apresentacao,preco,estoque\n%s,Produto,Caixa,%s,4\n".formatted(EAN, valor);
        var arquivo = new MockMultipartFile("arquivo", "precos.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        return admin(multipart("/api/v1/importacoes").file(arquivo)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IMPORTACAO_CONCLUIDA"))
                .andExpect(jsonPath("$.totalLinhas").value(1))
                .andExpect(jsonPath("$.atualizados").value(1))
                .andExpect(jsonPath("$.rejeitados").value(0)).andReturn();
    }

    private void concorrer(Callable<?> primeira, Callable<?> segunda) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            var transacao = transacoes.getTransaction(new DefaultTransactionDefinition());
            Future<?> pendente;
            try {
                primeira.call();
                pendente = executor.submit(segunda);
                aguardarBloqueio(pendente);
                transacoes.commit(transacao);
            } finally {
                if (!transacao.isCompleted()) {
                    transacoes.rollback(transacao);
                }
            }
            pendente.get(15, TimeUnit.SECONDS);
        }
    }

    private void aguardarBloqueio(Future<?> pendente) throws Exception {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < limite) {
            // Confirma que a segunda transação espera pela conexão que executou a primeira.
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_locks
                    WHERE NOT granted AND pg_backend_pid() = ANY (pg_blocking_pids(pid)))
                    """, Boolean.class))) {
                return;
            }
            if (pendente.isDone()) {
                pendente.get();
                break;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("A segunda operação não aguardou o bloqueio da primeira no PostgreSQL.");
    }
}
