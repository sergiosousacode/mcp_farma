package br.com.mcpfarma.produto;

import br.com.mcpfarma.config.PostgresTestConfiguration;
import br.com.mcpfarma.mcp.ProdutoMcpTools;
import br.com.mcpfarma.produto.dto.ProdutoAdminDTO;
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
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
class ProdutoAdminIntegrationTest {

    private static final String ADMIN = "/api/v1/admin/produtos";
    private static final String LEGADO = "/api/v1/produtos";
    private static final String EAN = "7891234567895";
    private static final String OUTRO_EAN = "96385074";
    private static final String TERCEIRO_EAN = "7891234567888";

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

    @BeforeEach
    void limparCatalogo() {
        jdbc.update("DELETE FROM preco");
        jdbc.update("DELETE FROM estoque");
        jdbc.update("DELETE FROM produto");
    }

    @Test
    void listaAtivosEInativosComEnvelopeFixoEOrdenacaoPorNomeEId() throws Exception {
        long ultimo = inserir("Z", EAN, "Zinco", true, false);
        long primeiro = inserir("A1", OUTRO_EAN, "Alfa", false, true);
        long segundo = inserir("A2", TERCEIRO_EAN, "Alfa", true, false);

        admin(get(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.*", hasSize(5)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].id").value(primeiro))
                .andExpect(jsonPath("$.items[0].ativo").value(false))
                .andExpect(jsonPath("$.items[1].id").value(segundo))
                .andExpect(jsonPath("$.items[2].id").value(ultimo));

        admin(get(ADMIN).param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(segundo));

        admin(get(ADMIN).param("page", "3").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    void combinaFiltrosENaoInterpretaMetacaracteresDoNome() throws Exception {
        long id = inserir("DIP-01", EAN, "Dipirona %_ gotas", false, true);
        inserir("DIP-02", OUTRO_EAN, "Dipirona comum", true, false);

        admin(get(ADMIN).param("nome", "pIrOnA %_").param("ean", EAN)
                        .param("codigoInterno", "DIP-01").param("ativo", "false").param("publicavel", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id));
        admin(get(ADMIN).param("nome", "%_"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        admin(get(ADMIN).param("codigoInterno", "dip-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        admin(get(ADMIN).param("codigoInterno", "DIP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        admin(get(ADMIN).param("ean", EAN.substring(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        admin(get(ADMIN).param("nome", "DIPIRONA").param("ean", EAN).param("ativo", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "page,abc", "page,''", "page,2147483647",
            "size,0", "size,101", "size,abc", "ativo,sim", "publicavel,1", "nome,' '"})
    void rejeitaParametrosInvalidosDaListagem(String parametro, String valor) throws Exception {
        admin(get(ADMIN).param(parametro, valor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.parametro").value(parametro));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void detalhaProdutosAtivosEInativos(boolean ativo) throws Exception {
        long id = inserir("DET", EAN, "Detalhe", ativo, true);
        admin(get(ADMIN + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ativo").value(ativo))
                .andExpect(jsonPath("$.publicavel").value(true))
                .andExpect(jsonPath("$.ean").value(EAN));
    }

    @Test
    void distingueProdutoInexistenteDeIdInvalido() throws Exception {
        admin(get(ADMIN + "/{id}", Long.MAX_VALUE)).andExpect(status().isNotFound());
        admin(get(ADMIN + "/0")).andExpect(status().isBadRequest());
        admin(get(ADMIN + "/abc")).andExpect(status().isBadRequest());
        admin(put(ADMIN + "/{id}", Long.MAX_VALUE), cadastro("AUSENTE")).andExpect(status().isNotFound());
        admin(put(ADMIN + "/{id}/estado", Long.MAX_VALUE), estado(true, false))
                .andExpect(status().isNotFound());
    }

    @Test
    void cadastraProdutoCompletoComLocationEEstadoPadrao() throws Exception {
        var resultado = admin(post(ADMIN), cadastroCompleto())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ativo").value(true))
                .andExpect(jsonPath("$.publicavel").value(false))
                .andExpect(jsonPath("$.criadoEm").isNotEmpty())
                .andExpect(jsonPath("$.codigoInterno").value("COMPLETO"))
                .andExpect(jsonPath("$.ean").value(EAN))
                .andExpect(jsonPath("$.nome").value("Produto"))
                .andExpect(jsonPath("$.apresentacao").value("Caixa"))
                .andExpect(jsonPath("$.principioAtivo").value("Paracetamol"))
                .andExpect(jsonPath("$.concentracao").value("100 mg"))
                .andExpect(jsonPath("$.fabricante").value("Fabricante"))
                .andExpect(jsonPath("$.registroMs").value("1234"))
                .andExpect(jsonPath("$.sujeitoPrescricao").value(true))
                .andReturn();
        var produto = produto(resultado);
        assertThat(resultado.getResponse().getHeader("Location")).isEqualTo(ADMIN + "/" + produto.id());
        var lido = admin(get(ADMIN + "/{id}", produto.id())).andExpect(status().isOk()).andReturn();
        assertThat(produto(lido)).isEqualTo(produto);
    }

    @Test
    void aceitaUmUnicoIdentificadorERejeitaAusenciaDosDois() throws Exception {
        admin(post(ADMIN), cadastro("SO-CODIGO"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ean").isEmpty());
        admin(post(ADMIN), cadastro(null).put("ean", EAN))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.codigoInterno").isEmpty());
        admin(post(ADMIN), cadastro(null))
                .andExpect(status().isBadRequest());
        assertThat(quantidadeProdutos()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource({"codigoInterno,81", "nome,201", "apresentacao,201", "principioAtivo,201",
            "concentracao,101", "fabricante,151", "registroMs,21"})
    void rejeitaCamposAcimaDoLimiteDaV1(String campo, int limiteExcedido) throws Exception {
        admin(post(ADMIN), cadastro("LIMITE").put(campo, "x".repeat(limiteExcedido)))
                .andExpect(status().isBadRequest());
        assertThat(quantidadeProdutos()).isZero();
    }

    @Test
    void rejeitaNomeApresentacaoEEanInvalidosSemDetalhesInternos() throws Exception {
        var semNome = cadastro("INVALIDO");
        semNome.remove("nome");
        admin(post(ADMIN), semNome).andExpect(status().isBadRequest());
        admin(post(ADMIN), cadastro("INVALIDO").put("apresentacao", " "))
                .andExpect(status().isBadRequest());
        admin(post(ADMIN), cadastro("INVALIDO").put("ean", "7891234567890"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").value("EAN/GTIN inválido: formato ou dígito verificador incorreto."));

        var corpoInvalido = admin(post(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\": detalhe-interno-sensivel}"))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(json.readTree(corpoInvalido.getResponse().getContentAsByteArray()))
                .isEqualTo(json.readTree("{\"mensagem\":\"Corpo da requisição inválido.\"}"));
        assertThat(quantidadeProdutos()).isZero();
    }

    @Test
    void editaLimpandoOpcionaisEPreservaIdentidadeEEstado() throws Exception {
        var criado = produto(admin(post(ADMIN), cadastroCompleto()).andExpect(status().isCreated()).andReturn());
        jdbc.update("UPDATE produto SET ativo = false, publicavel = true WHERE id = ?", criado.id());

        var atualizado = produto(admin(put(ADMIN + "/{id}", criado.id()), cadastro(null).put("nome", "Novo nome"))
                .andExpect(status().isOk()).andReturn());

        assertThat(atualizado.id()).isEqualTo(criado.id());
        assertThat(atualizado.criadoEm()).isEqualTo(criado.criadoEm());
        assertThat(atualizado.nome()).isEqualTo("Novo nome");
        assertThat(atualizado.ean()).isEqualTo(EAN);
        assertThat(atualizado.ativo()).isFalse();
        assertThat(atualizado.publicavel()).isTrue();
        assertThat(atualizado.codigoInterno()).isNull();
        assertThat(atualizado.principioAtivo()).isNull();
        assertThat(atualizado.concentracao()).isNull();
        assertThat(atualizado.fabricante()).isNull();
        assertThat(atualizado.registroMs()).isNull();
        assertThat(atualizado.sujeitoPrescricao()).isFalse();
        assertThat(produto(admin(get(ADMIN + "/{id}", criado.id())).andExpect(status().isOk()).andReturn()))
                .isEqualTo(atualizado);
    }

    @Test
    void incluiEanERejeitaAlteracaoOuRemocaoExplicita() throws Exception {
        long id = inserir("SEM-EAN", null, "Produto", true, false);
        admin(put(ADMIN + "/{id}", id), cadastro(null))
                .andExpect(status().isBadRequest());
        admin(put(ADMIN + "/{id}", id), cadastro(null).put("ean", EAN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ean").value(EAN));
        admin(put(ADMIN + "/{id}", id), cadastro("NOVO").put("ean", EAN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigoInterno").value("NOVO"));
        admin(put(ADMIN + "/{id}", id), cadastro("IGNORADO").put("ean", OUTRO_EAN))
                .andExpect(status().isConflict());
        admin(put(ADMIN + "/{id}", id), cadastro("IGNORADO").putNull("ean"))
                .andExpect(status().isConflict());
        admin(put(ADMIN + "/{id}", id), cadastro("IGNORADO").put("ean", " "))
                .andExpect(status().isConflict());
        admin(get(ADMIN + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ean").value(EAN))
                .andExpect(jsonPath("$.codigoInterno").value("NOVO"));
    }

    @ParameterizedTest
    @CsvSource({"ean,7891234567895", "codigoInterno,OCUPADO"})
    void rejeitaDuplicidadeNoCadastroENaEdicaoSemExporSql(String campo, String valor) throws Exception {
        inserir("OCUPADO", EAN, "Dono", true, false);
        long id = inserir("LIVRE", null, "Original", true, false);
        var conflito = cadastro("LIVRE").put(campo, valor);
        if (campo.equals("ean")) {
            conflito.put("codigoInterno", "NOVO");
        }

        for (var requisicao : List.of(post(ADMIN), put(ADMIN + "/{id}", id))) {
            var resultado = admin(requisicao, conflito).andExpect(status().isConflict()).andReturn();
            assertThat(json.readTree(resultado.getResponse().getContentAsByteArray())).isEqualTo(
                    json.readTree("{\"mensagem\":\"EAN ou código interno já cadastrado.\"}"));
        }
        assertThat(quantidadeProdutos()).isEqualTo(2);
        admin(get(ADMIN + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Original"))
                .andExpect(jsonPath("$.codigoInterno").value("LIVRE"))
                .andExpect(jsonPath("$.ean").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"ean,7891234567895", "codigoInterno,MESMO"})
    void cadastrosConcorrentesComMesmoIdentificadorTemUmVencedor(String campo, String valor) throws Exception {
        var a = cadastro("A").put(campo, valor);
        var b = cadastro("B").put(campo, valor);
        var respostas = concorrer(
                () -> admin(post(ADMIN), a).andReturn(),
                () -> admin(post(ADMIN), b).andReturn());
        assertThat(statusDasRespostas(respostas)).containsExactlyInAnyOrder(201, 409);
        assertThat(quantidadeProdutos()).isOne();
    }

    @ParameterizedTest
    @CsvSource({"ean,7891234567895", "codigoInterno,MESMO"})
    void edicoesDeProdutosDistintosComMesmoIdentificadorTemUmVencedor(String campo, String valor) throws Exception {
        long idA = inserir("A", null, "Original A", true, false);
        long idB = inserir("B", null, "Original B", true, false);
        var respostas = concorrer(
                () -> admin(put(ADMIN + "/{id}", idA), cadastro("A").put(campo, valor)).andReturn(),
                () -> admin(put(ADMIN + "/{id}", idB), cadastro("B").put(campo, valor)).andReturn());
        assertThat(statusDasRespostas(respostas)).containsExactlyInAnyOrder(200, 409);
        assertThat(quantidadeProdutos()).isEqualTo(2);
    }

    @Test
    void apenasUmDeDoisEansDistintosPodeSerIncluidoSimultaneamenteNoMesmoProduto() throws Exception {
        long id = inserir("ORIGINAL", null, "Original", true, false);
        var respostas = concorrer(
                () -> admin(put(ADMIN + "/{id}", id), cadastro("A").put("ean", EAN)).andReturn(),
                () -> admin(put(ADMIN + "/{id}", id), cadastro("B").put("ean", OUTRO_EAN)).andReturn());
        assertThat(statusDasRespostas(respostas)).containsExactlyInAnyOrder(200, 409);
        var vencedor = respostas.stream().filter(r -> r.getResponse().getStatus() == 200).findFirst().orElseThrow();
        var produto = produto(vencedor);
        assertThat(produto.ean()).isIn(EAN, OUTRO_EAN);
        assertThat(produto(admin(get(ADMIN + "/{id}", id)).andExpect(status().isOk()).andReturn()))
                .isEqualTo(produto);
        assertThat(quantidadeProdutos()).isOne();
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void atualizaEstadoPreservandoCadastroPrecoEstoqueEVisibilidade(boolean ativo, boolean publicavel)
            throws Exception {
        var original = produto(admin(post(ADMIN), cadastroCompleto()).andExpect(status().isCreated()).andReturn());
        long id = original.id();
        jdbc.update("INSERT INTO preco (produto_id, valor, registrado_em) VALUES (?, 5.00, '2025-01-01T00:00:00Z')",
                id);
        jdbc.update("INSERT INTO preco (produto_id, valor, registrado_em) VALUES (?, 8.50, '2025-02-01T00:00:00Z')",
                id);
        jdbc.update("INSERT INTO estoque (produto_id, quantidade) VALUES (?, 17)", id);
        var historicoPreco = jdbc.queryForList("SELECT * FROM preco WHERE produto_id = ? ORDER BY id", id);
        var estoque = jdbc.queryForMap("SELECT * FROM estoque WHERE produto_id = ?", id);

        var resposta = produto(admin(put(ADMIN + "/{id}/estado", id), estado(ativo, publicavel))
                .andExpect(status().isOk()).andReturn());
        assertThat(resposta.ativo()).isEqualTo(ativo);
        assertThat(resposta.publicavel()).isEqualTo(publicavel);
        assertThat(resposta).usingRecursiveComparison().ignoringFields("ativo", "publicavel").isEqualTo(original);
        assertThat(produto(admin(get(ADMIN + "/{id}", id)).andExpect(status().isOk()).andReturn()))
                .isEqualTo(resposta);
        assertThat(jdbc.queryForList("SELECT * FROM preco WHERE produto_id = ? ORDER BY id", id))
                .isEqualTo(historicoPreco);
        assertThat(jdbc.queryForMap("SELECT * FROM estoque WHERE produto_id = ?", id)).isEqualTo(estoque);

        admin(get(LEGADO).param("nome", "produto"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(ativo ? 1 : 0)));
        admin(get(LEGADO + "/ean/{ean}", EAN)).andExpect(status().is(ativo ? 200 : 404));
        var disponibilidade = admin(get(LEGADO + "/ean/{ean}/disponibilidade", EAN))
                .andExpect(status().is(ativo ? 200 : 404));
        if (ativo) {
            disponibilidade.andExpect(jsonPath("$.precoAtual").value(8.50))
                    .andExpect(jsonPath("$.estoqueDisponivel").value(17));
        }
        admin(get("/api/v1/catalogo-publico/produtos")).andExpect(status().isForbidden());

        var divulgavel = new ProdutoDivulgavelDTO(EAN, "Produto", "Caixa");
        assertThat(mcp.consultarProdutoPorEan(EAN)).isEqualTo(ativo && publicavel ? divulgavel : null);
        assertThat(mcp.buscarProdutosPorNome("pRODuto"))
                .isEqualTo(ativo && publicavel ? List.of(divulgavel) : List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"ativo\":true}", "{\"publicavel\":false}",
            "{\"ativo\":null,\"publicavel\":false}", "{\"ativo\":true,\"publicavel\":null}",
            "{\"ativo\":\"true\",\"publicavel\":false}", "{\"ativo\":true,\"publicavel\":1}"})
    void exigeDoisBooleanosNoEstado(String corpo) throws Exception {
        long id = inserir("ESTADO", null, "Estado", false, true);
        admin(put(ADMIN + "/{id}/estado", id).contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isBadRequest());
        admin(get(ADMIN + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(false))
                .andExpect(jsonPath("$.publicavel").value(true));
    }

    @ParameterizedTest
    @CsvSource({"GET,''", "GET,/1", "POST,''", "PUT,/1", "PUT,/1/estado"})
    void exigeAdminNosCincoEndpoints(String metodo, String sufixo) throws Exception {
        var verbo = HttpMethod.valueOf(metodo);
        var corpo = sufixo.endsWith("/estado") ? estado(true, false) : cadastro("PROTEGIDO");
        mvc.perform(request(verbo, ADMIN + sufixo)
                        .contentType(MediaType.APPLICATION_JSON).content(corpo.toString()))
                .andExpect(status().isUnauthorized());
        mvc.perform(request(verbo, ADMIN + sufixo).with(user("operador").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON).content(corpo.toString()))
                .andExpect(status().isForbidden());
        assertThat(quantidadeProdutos()).isZero();
    }

    private long inserir(String codigoInterno, String ean, String nome, boolean ativo, boolean publicavel) {
        return jdbc.queryForObject("""
                INSERT INTO produto (codigo_interno, ean, nome, apresentacao, ativo, publicavel)
                VALUES (?, ?, ?, 'Caixa', ?, ?)
                RETURNING id
                """, Long.class, codigoInterno, ean, nome, ativo, publicavel);
    }

    private long quantidadeProdutos() {
        return jdbc.queryForObject("SELECT count(*) FROM produto", Long.class);
    }

    private ResultActions admin(MockHttpServletRequestBuilder requisicao) throws Exception {
        return mvc.perform(requisicao.with(user("admin").roles("ADMIN")));
    }

    private ResultActions admin(MockHttpServletRequestBuilder requisicao, ObjectNode corpo) throws Exception {
        return admin(requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo.toString()));
    }

    private ProdutoAdminDTO produto(MvcResult resultado) {
        return json.readValue(resultado.getResponse().getContentAsByteArray(), ProdutoAdminDTO.class);
    }

    private ObjectNode cadastro(String codigoInterno) {
        var cadastro = json.createObjectNode().put("nome", "Produto").put("apresentacao", "Caixa");
        if (codigoInterno != null) {
            cadastro.put("codigoInterno", codigoInterno);
        }
        return cadastro;
    }

    private ObjectNode cadastroCompleto() {
        return cadastro("COMPLETO").put("ean", EAN).put("principioAtivo", "Paracetamol")
                .put("concentracao", "100 mg").put("fabricante", "Fabricante")
                .put("registroMs", "1234").put("sujeitoPrescricao", true);
    }

    private ObjectNode estado(boolean ativo, boolean publicavel) {
        return json.createObjectNode().put("ativo", ativo).put("publicavel", publicavel);
    }

    private static List<Integer> statusDasRespostas(List<MvcResult> respostas) {
        return respostas.stream().map(resultado -> resultado.getResponse().getStatus()).toList();
    }

    private static List<MvcResult> concorrer(Callable<MvcResult> primeira, Callable<MvcResult> segunda)
            throws Exception {
        var prontas = new CountDownLatch(2);
        var iniciar = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(aguardarInicio(primeira, prontas, iniciar));
            var b = executor.submit(aguardarInicio(segunda, prontas, iniciar));
            boolean ambasProntas = prontas.await(10, TimeUnit.SECONDS);
            iniciar.countDown();
            assertThat(ambasProntas).isTrue();
            return List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        }
    }

    private static Callable<MvcResult> aguardarInicio(
            Callable<MvcResult> requisicao, CountDownLatch prontas, CountDownLatch iniciar) {
        return () -> {
            prontas.countDown();
            if (!iniciar.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Tempo para iniciar a requisição concorrente excedido.");
            }
            return requisicao.call();
        };
    }
}
