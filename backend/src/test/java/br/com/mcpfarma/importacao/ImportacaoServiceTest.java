package br.com.mcpfarma.importacao;

import br.com.mcpfarma.config.PostgresTestConfiguration;
import br.com.mcpfarma.importacao.dto.ImportacaoResultadoDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ImportacaoServiceTest {

    @MockitoBean(enforceOverride = true)
    private UserDetailsService userDetailsService;

    @Autowired
    private ImportacaoService service;

    @Autowired
    private ImportacaoRepository importacoes;

    @Autowired
    private ImportacaoErroRepository erros;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ProdutoImportacaoService produtoImportacao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void rejeitaCabecalhoIncompletoAntesDeProcessarLinhas() {
        assertThrows(DadosImportacaoInvalidosException.class,
                () -> importar("ean,nome\n7891234567895,Produto\n"));

        Importacao historico = ultimaImportacao();
        assertEquals("IMPORTACAO_FALHOU", historico.getStatus());
        assertEquals(0, historico.getTotalLinhas());
        assertEquals(0, historico.getRejeitadas());
        assertNotNull(historico.getFinalizadaEm());
    }

    @Test
    void rejeitaDadosForaDosLimitesDoBancoEContinua() {
        ImportacaoResultadoDTO resultado = importar("""
                ean,nome,apresentacao,preco,estoque
                7891234567895,Produto,Caixa,1E+10,1
                7891234567895,%s,Caixa,10,1
                7891234567895,Produto,%s,10,1
                7891234567895,Produto,Caixa,1.001,1
                7891234567895,Produto,Caixa,9999999999.99,1
                """.formatted("a".repeat(201), "b".repeat(201)));

        assertEquals(new ImportacaoResultadoDTO(5, 1, 0, 4, "IMPORTACAO_COM_ERROS"), resultado);
        Importacao historico = verificarHistorico("IMPORTACAO_COM_ERROS", 5, 1, 4);
        assertEquals(List.of(2, 3, 4, 5),
                erros.findByImportacaoIdOrderByNumeroLinhaAsc(historico.getId()).stream()
                        .map(ImportacaoErro::getNumeroLinha).toList());
    }

    @Test
    void preservaOrdemEMensagensQuandoUmaLinhaTemMaisDeUmErro() {
        String textoLongo = "a".repeat(201);
        ImportacaoResultadoDTO resultado = importar("""
                ean,nome,apresentacao,preco,estoque
                ,,Caixa,invalido,1
                ,,Caixa,10,invalido
                ,,Caixa,-1,1
                ,%s,Caixa,-1,1
                ,%s,Caixa,10,1
                7891234567895,Produto,%s,1.001,1
                """.formatted(textoLongo, textoLongo, textoLongo));

        assertEquals(new ImportacaoResultadoDTO(6, 0, 0, 6, "IMPORTACAO_COM_ERROS"), resultado);
        Importacao historico = verificarHistorico("IMPORTACAO_COM_ERROS", 6, 0, 6);
        assertEquals(List.of(
                "Preço inválido: informe um valor decimal.",
                "Estoque inválido: informe um número inteiro.",
                "Nome e apresentação são obrigatórios.",
                "Preço ou estoque negativo.",
                "EAN/GTIN inválido: formato ou dígito verificador incorreto.",
                "Nome e apresentação devem ter até 200 caracteres."),
                erros.findByImportacaoIdOrderByNumeroLinhaAsc(historico.getId()).stream()
                        .map(ImportacaoErro::getMotivo).toList());
    }

    @Test
    void importaCsvValidoComCadastroEAtualizacaoNosLimitesDeTexto() {
        ImportacaoResultadoDTO resultado = importar("""
                estoque,preco,apresentacao,nome,ean
                1,"12,34",%s,%s,96385074
                2,"12,34",Caixa,Atualizado,96385074
                """.formatted("a".repeat(200), "b".repeat(200)));

        assertEquals(new ImportacaoResultadoDTO(2, 1, 1, 0, "IMPORTACAO_CONCLUIDA"), resultado);
        Importacao historico = verificarHistorico("IMPORTACAO_CONCLUIDA", 2, 2, 0);
        assertTrue(erros.findByImportacaoIdOrderByNumeroLinhaAsc(historico.getId()).isEmpty());
        assertEquals("Atualizado", jdbc.queryForObject(
                "SELECT nome FROM produto WHERE ean = '96385074'", String.class));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void publicaHistoricoERejeicoesDeCsvInvalidoPelaApi() throws Exception {
        String rota = "/api/v1/importacoes";
        Importacao anterior = importacoes.save(new Importacao("anterior.csv"));

        mvc.perform(multipart(rota).file(arquivo("""
                ean,nome,apresentacao,preco,estoque
                7891234567890,GTIN inválido,Caixa,12,1
                7891234567895,Preço inválido,Caixa,conteudo-do-preco,1
                7891234567895,Estoque inválido,Caixa,12,conteudo-do-estoque
                7891234567895,Coluna ausente,Caixa,12
                """)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalLinhas").value(4))
                .andExpect(jsonPath("$.cadastrados").value(0))
                .andExpect(jsonPath("$.atualizados").value(0))
                .andExpect(jsonPath("$.rejeitados").value(4))
                .andExpect(jsonPath("$.status").value("IMPORTACAO_COM_ERROS"));

        Long id = verificarHistorico("IMPORTACAO_COM_ERROS", 4, 0, 4).getId();
        mvc.perform(get(rota))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[1].id").value(anterior.getId()));
        mvc.perform(get(rota + "/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.nomeArquivo").value("produtos.csv"))
                .andExpect(jsonPath("$.status").value("IMPORTACAO_COM_ERROS"))
                .andExpect(jsonPath("$.totalLinhas").value(4))
                .andExpect(jsonPath("$.importadas").value(0))
                .andExpect(jsonPath("$.rejeitadas").value(4))
                .andExpect(jsonPath("$.iniciadaEm").isNotEmpty())
                .andExpect(jsonPath("$.finalizadaEm").isNotEmpty());
        mvc.perform(get(rota + "/{id}/erros", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").isNumber())
                .andExpect(jsonPath("$[0].numeroLinha").value(2))
                .andExpect(jsonPath("$[0].motivo").value("EAN/GTIN inválido: formato ou dígito verificador incorreto."))
                .andExpect(jsonPath("$[1].numeroLinha").value(3))
                .andExpect(jsonPath("$[1].motivo").value("Preço inválido: informe um valor decimal."))
                .andExpect(jsonPath("$[2].numeroLinha").value(4))
                .andExpect(jsonPath("$[2].motivo").value("Estoque inválido: informe um número inteiro."))
                .andExpect(jsonPath("$[3].numeroLinha").value(5))
                .andExpect(jsonPath("$[3].motivo").value("Coluna ausente na linha: estoque"));
        mvc.perform(get(rota + "/{id}", Long.MAX_VALUE)).andExpect(status().isNotFound());
        mvc.perform(get(rota + "/{id}/erros", Long.MAX_VALUE)).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @WithMockUser(roles = "ADMIN")
    @CsvSource(delimiter = '|', nullValues = "AUSENTE", textBlock = """
            AUSENTE                       | AUSENTE      | 200
            AUSENTE                       | same-origin  | 200
            http://localhost              | AUSENTE      | 200
            http://localhost:80           | same-origin  | 200
            https://localhost             | same-origin  | 403
            http://localhost:8081         | same-origin  | 403
            http://localhost.externo.test | same-origin  | 403
            https://externo.test          | AUSENTE      | 403
            null                          | same-origin  | 403
            http://localhost              | cross-site   | 403
            AUSENTE                       | cross-site   | 403
            AUSENTE                       | same-site    | 403
            http://localhost              | inválido     | 403
            http://localhost/caminho      | same-origin  | 403
            http://conta@localhost        | same-origin  | 403
            http://localhost:99999        | same-origin  | 403
            http://localhost:             | same-origin  | 403
            http://localhost,https://externo.test | same-origin | 403
            """)
    void validaSinaisDeOrigemAntesDeImportar(String origem, String fetchSite, int statusEsperado) throws Exception {
        long historicosAntes = importacoes.count();
        var requisicao = multipart("/api/v1/importacoes")
                .file(arquivo("ean,nome,apresentacao,preco,estoque\n"))
                .header("Forwarded", "proto=https;host=externo.test")
                .header("X-Forwarded-Host", "externo.test")
                .header("X-Forwarded-Proto", "https");
        if (origem != null) {
            requisicao.header("Origin", origem);
        }
        if (fetchSite != null) {
            requisicao.header("Sec-Fetch-Site", fetchSite);
        }

        mvc.perform(requisicao).andExpect(status().is(statusEsperado));
        assertEquals(historicosAntes + (statusEsperado == 200 ? 1 : 0), importacoes.count());
    }

    @Test
    void usaOrigemPublicaConfiguradaEmVezDosCabecalhosDoProxy() {
        OrigemImportacao origem = new OrigemImportacao("https://admin.exemplo.test");
        MockHttpServletRequest requisicao = new MockHttpServletRequest();
        requisicao.addHeader("X-Forwarded-Host", "externo.test");
        requisicao.addHeader("X-Forwarded-Proto", "https");
        requisicao.addHeader("Origin", "https://admin.exemplo.test:443");
        assertTrue(origem.permitida(requisicao));

        requisicao.removeHeader("Origin");
        requisicao.addHeader("Origin", "https://externo.test");
        assertFalse(origem.permitida(requisicao));
        requisicao.addHeader("Origin", "https://admin.exemplo.test");
        assertFalse(origem.permitida(requisicao));
    }

    @Test
    void falhaDeEstoqueReverteLinhaERegistraContadoresJaConfirmados() {
        jdbc.execute("ALTER TABLE estoque ADD CONSTRAINT estoque_teste CHECK (quantidade <> 77)");
        try {
            assertThrows(DataIntegrityViolationException.class, () -> importar("""
                    ean,nome,apresentacao,preco,estoque
                    4006381333931,Confirmado,Caixa,12,1
                    invalido,Rejeitado,Caixa,12,1
                    5901234123457,Revertido,Caixa,12,77
                    """));

            verificarHistorico("IMPORTACAO_FALHOU", 2, 1, 1);

            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM produto p
                    JOIN preco pr ON pr.produto_id = p.id
                    JOIN estoque e ON e.produto_id = p.id
                    WHERE p.ean = '4006381333931'
                    """, Integer.class));
            assertEquals(0, jdbc.queryForObject(
                    "SELECT count(*) FROM produto WHERE ean = '5901234123457'", Integer.class));

            assertThrows(DataIntegrityViolationException.class, () -> importar("""
                    ean,nome,apresentacao,preco,estoque
                    4006381333931,Alteracao revertida,Cartela,35,77
                    """));
            verificarHistorico("IMPORTACAO_FALHOU", 0, 0, 0);
            Long produtoId = jdbc.queryForObject("""
                    SELECT id FROM produto
                    WHERE ean = '4006381333931' AND nome = 'Confirmado' AND apresentacao = 'Caixa'
                    """, Long.class);
            assertEquals(List.of(new BigDecimal("12.00")), historicoPrecos(produtoId));
            assertEquals(List.of(1), registrosEstoque(produtoId));
        } finally {
            jdbc.execute("ALTER TABLE estoque DROP CONSTRAINT estoque_teste");
        }
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void reimportaPrecoEEstoqueEMostraDisponibilidadeAtual() throws Exception {
        String ean = "9780140328721";
        String rota = "/api/v1/produtos/ean/{ean}/disponibilidade";

        assertEquals(new ImportacaoResultadoDTO(1, 1, 0, 0, "IMPORTACAO_CONCLUIDA"),
                importar("""
                        ean,nome,apresentacao,preco,estoque
                        9780140328721,Produto inicial,Caixa,10.50,8
                        """));
        Long produtoId = jdbc.queryForObject("SELECT id FROM produto WHERE ean = ?", Long.class, ean);
        assertEquals(List.of(new BigDecimal("10.50")), historicoPrecos(produtoId));
        assertEquals(List.of(8), registrosEstoque(produtoId));

        assertEquals(new ImportacaoResultadoDTO(1, 0, 1, 0, "IMPORTACAO_CONCLUIDA"),
                importar("""
                        ean,nome,apresentacao,preco,estoque
                        9780140328721,Produto atualizado,Cartela,12.70,3
                        """));
        assertEquals(List.of(new BigDecimal("10.50"), new BigDecimal("12.70")), historicoPrecos(produtoId));
        assertEquals(List.of(3), registrosEstoque(produtoId));

        assertEquals(new ImportacaoResultadoDTO(1, 0, 1, 0, "IMPORTACAO_CONCLUIDA"),
                importar("""
                        ean,nome,apresentacao,preco,estoque
                        9780140328721,Produto atualizado,Cartela,"12,7",0
                        """));
        assertEquals(List.of(produtoId), jdbc.queryForList(
                "SELECT id FROM produto WHERE ean = ?", Long.class, ean));
        assertEquals(List.of(new BigDecimal("10.50"), new BigDecimal("12.70")), historicoPrecos(produtoId));
        assertEquals(List.of(0), registrosEstoque(produtoId));

        // Com o mesmo horário, o maior ID desempata o preço atual.
        jdbc.update("UPDATE preco SET registrado_em = TIMESTAMPTZ '2026-01-01 10:00:00+00' WHERE produto_id = ?",
                produtoId);
        mvc.perform(get(rota, ean))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(produtoId))
                .andExpect(jsonPath("$.ean").value(ean))
                .andExpect(jsonPath("$.nome").value("Produto atualizado"))
                .andExpect(jsonPath("$.apresentacao").value("Cartela"))
                .andExpect(jsonPath("$.precoAtual").value(12.70))
                .andExpect(jsonPath("$.estoqueDisponivel").value(0));

        // Um horário mais recente tem precedência sobre o ID.
        jdbc.update("""
                UPDATE preco SET registrado_em = TIMESTAMPTZ '2026-01-01 11:00:00+00'
                WHERE id = (SELECT min(id) FROM preco WHERE produto_id = ?)
                """, produtoId);
        mvc.perform(get(rota, ean))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precoAtual").value(10.50));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void precoVigenteSegueAOrdemDasGravacoesComTransacoesSobrepostas() throws Exception {
        String ean = "5012345678900";
        importar("""
                ean,nome,apresentacao,preco,estoque
                %s,Inicial,Caixa,10.00,1
                """.formatted(ean));

        var transacaoIniciada = new CompletableFuture<Void>();
        var importacaoMaisNovaConcluida = new CompletableFuture<Void>();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var linhaMaisAntiga = executor.submit(() ->
                    new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                        // Fixa o início da transação PostgreSQL antes de a outra gravar.
                        jdbc.queryForObject("SELECT 1", Integer.class);
                        transacaoIniciada.complete(null);
                        importacaoMaisNovaConcluida.orTimeout(10, TimeUnit.SECONDS).join();
                        produtoImportacao.salvar(ean, "Última gravação", "Caixa", new BigDecimal("30.00"), 9);
                    }));
            try {
                transacaoIniciada.get(10, TimeUnit.SECONDS);
                importar("""
                        ean,nome,apresentacao,preco,estoque
                        %s,Atualizado,Caixa,20.00,4
                        """.formatted(ean));
            } finally {
                importacaoMaisNovaConcluida.complete(null);
            }
            linhaMaisAntiga.get(10, TimeUnit.SECONDS);
        }

        Long produtoId = jdbc.queryForObject("SELECT id FROM produto WHERE ean = ?", Long.class, ean);
        assertEquals(List.of(new BigDecimal("10.00"), new BigDecimal("20.00"), new BigDecimal("30.00")),
                historicoPrecos(produtoId));
        mvc.perform(get("/api/v1/produtos/ean/{ean}/disponibilidade", ean))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precoAtual").value(30.00))
                .andExpect(jsonPath("$.estoqueDisponivel").value(9));
    }

    private List<BigDecimal> historicoPrecos(Long produtoId) {
        return jdbc.queryForList("SELECT valor FROM preco WHERE produto_id = ? ORDER BY id", BigDecimal.class, produtoId);
    }

    private List<Integer> registrosEstoque(Long produtoId) {
        return jdbc.queryForList("SELECT quantidade FROM estoque WHERE produto_id = ?", Integer.class, produtoId);
    }

    @Test
    void falhaAoGravarRejeicaoPreservaApenasOsResultadosConfirmados() {
        jdbc.execute("""
                ALTER TABLE importacao_erro ADD CONSTRAINT rejeicao_teste
                CHECK (numero_linha <> 3) NOT VALID
                """);
        try {
            DataIntegrityViolationException erro = assertThrows(DataIntegrityViolationException.class,
                    () -> importar("""
                            ean,nome,apresentacao,preco,estoque
                            036000291452,Confirmado,Caixa,12,1
                            invalido,Rejeitado,Caixa,12,1
                            042100005264,Nao processado,Caixa,12,1
                            """));

            assertTrue(erro.getMostSpecificCause().getMessage().contains("rejeicao_teste"));
            Importacao historico = verificarHistorico("IMPORTACAO_FALHOU", 1, 1, 0);
            assertTrue(erros.findByImportacaoIdOrderByNumeroLinhaAsc(historico.getId()).isEmpty());
            assertEquals(1, jdbc.queryForObject(
                    "SELECT count(*) FROM produto WHERE ean = '036000291452'", Integer.class));
            assertEquals(0, jdbc.queryForObject(
                    "SELECT count(*) FROM produto WHERE ean = '042100005264'", Integer.class));
        } finally {
            jdbc.execute("ALTER TABLE importacao_erro DROP CONSTRAINT rejeicao_teste");
        }
    }

    @Test
    void falhaNaFinalizacaoPersisteEstadoTerminalEmOutraTransacao() {
        jdbc.execute("""
                ALTER TABLE importacao ADD CONSTRAINT finalizacao_teste
                CHECK (status <> 'IMPORTACAO_COM_ERROS') NOT VALID
                """);
        try {
            DataIntegrityViolationException erro = assertThrows(DataIntegrityViolationException.class,
                    () -> importar("""
                            ean,nome,apresentacao,preco,estoque
                            9780306406157,Confirmado,Caixa,12,1
                            invalido,Rejeitado,Caixa,12,1
                            """));

            assertTrue(erro.getMostSpecificCause().getMessage().contains("finalizacao_teste"));
            Importacao historico = verificarHistorico("IMPORTACAO_FALHOU", 2, 1, 1);
            assertEquals(1, erros.findByImportacaoIdOrderByNumeroLinhaAsc(historico.getId()).size());
            assertEquals(1, jdbc.queryForObject(
                    "SELECT count(*) FROM produto WHERE ean = '9780306406157'", Integer.class));
        } finally {
            jdbc.execute("ALTER TABLE importacao DROP CONSTRAINT finalizacao_teste");
        }
    }

    @Test
    void falhaSimultaneaPreservaErroDaOperacaoEAnexaErroDoHistorico() {
        jdbc.execute("""
                ALTER TABLE importacao
                ADD CONSTRAINT operacao_teste CHECK (status <> 'IMPORTACAO_CONCLUIDA') NOT VALID,
                ADD CONSTRAINT historico_teste CHECK (status <> 'IMPORTACAO_FALHOU') NOT VALID
                """);
        try {
            DataIntegrityViolationException erro = assertThrows(DataIntegrityViolationException.class,
                    () -> importar("ean,nome,apresentacao,preco,estoque\n"));

            assertTrue(erro.getMostSpecificCause().getMessage().contains("operacao_teste"));
            assertEquals(1, erro.getSuppressed().length);
            DataIntegrityViolationException falhaHistorico = assertInstanceOf(
                    DataIntegrityViolationException.class, erro.getSuppressed()[0]);
            assertTrue(falhaHistorico.getMostSpecificCause().getMessage().contains("historico_teste"));
            Importacao historico = ultimaImportacao();
            assertEquals("EM_ANDAMENTO", historico.getStatus());
            assertNull(historico.getFinalizadaEm());
        } finally {
            jdbc.execute("ALTER TABLE importacao DROP CONSTRAINT operacao_teste, DROP CONSTRAINT historico_teste");
        }
    }

    private Importacao verificarHistorico(String status, int total, int importadas, int rejeitadas) {
        Importacao historico = ultimaImportacao();
        assertEquals(status, historico.getStatus());
        assertEquals(total, historico.getTotalLinhas());
        assertEquals(importadas, historico.getImportadas());
        assertEquals(rejeitadas, historico.getRejeitadas());
        assertNotNull(historico.getFinalizadaEm());
        return historico;
    }

    private Importacao ultimaImportacao() {
        return importacoes.findAll(Sort.by(Sort.Direction.DESC, "id")).getFirst();
    }

    private ImportacaoResultadoDTO importar(String csv) {
        return service.importarCsv(arquivo(csv));
    }

    private MockMultipartFile arquivo(String csv) {
        return new MockMultipartFile("arquivo", "produtos.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
    }
}
