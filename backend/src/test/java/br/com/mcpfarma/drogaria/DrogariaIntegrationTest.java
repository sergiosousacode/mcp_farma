package br.com.mcpfarma.drogaria;

import br.com.mcpfarma.config.PostgresTestConfiguration;
import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationState;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Isolated
class DrogariaIntegrationTest {

    private static final String ROTA = "/api/v1/drogaria";

    @MockitoBean(enforceOverride = true)
    private UserDetailsService userDetailsService;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Flyway flyway;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void limparCadastro() {
        jdbc.update("DELETE FROM drogaria");
    }

    @Test
    void aplicaV1V2eV3eIniciaHibernateEmModoValidate() {
        flyway.validate();
        assertThat(flyway.info().applied())
                .allSatisfy(migration -> assertThat(migration.getState()).isEqualTo(MigrationState.SUCCESS))
                .extracting(migration -> migration.getVersion().getVersion())
                .containsExactly("1", "2", "3");
        assertThat(jdbc.queryForObject("""
                SELECT data_type FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'drogaria'
                  AND column_name = 'horario_funcionamento'
                """, String.class)).isEqualTo("jsonb");
        assertThat(entityManagerFactory.getProperties()).containsEntry("hibernate.hbm2ddl.auto", "validate");
        try (var entityManager = entityManagerFactory.createEntityManager()) {
            assertThat(entityManager.createQuery("SELECT count(p) FROM Produto p", Long.class).getSingleResult())
                    .isZero();
        }
    }

    @Test
    void retorna404AntesDoCadastro() throws Exception {
        mvc.perform(get(ROTA).with(user("admin").roles("ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void criaAtualizaEConsultaPreservandoAuditoria() throws Exception {
        var inicial = cadastroValido();
        inicial.put("id", 99);
        inicial.put("criadoEm", "2000-01-01T00:00:00Z");
        var criado = salvar(inicial)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", ROTA))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.telefone").value("+558533334444"))
                .andExpect(jsonPath("$.whatsapp").value("+5585998765432"))
                .andExpect(jsonPath("$.cep").value("60000000"))
                .andExpect(jsonPath("$.numero").value("S/N"))
                .andExpect(jsonPath("$.horarioFuncionamento.SEGUNDA[0].inicio").value("08:00"))
                .andExpect(jsonPath("$.horarioFuncionamento.DOMINGO").isEmpty())
                .andReturn();
        var original = resposta(criado);
        assertThat(original.atualizadoEm()).isEqualTo(original.criadoEm());
        assertThat(original.criadoEm()).isAfter(OffsetDateTime.parse("2000-01-01T00:00:00Z"));

        var novoCadastro = cadastroValido();
        novoCadastro.put("nomeFantasia", "Farmácia Atualizada");
        novoCadastro.remove("whatsapp");
        var modificado = salvar(novoCadastro)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nomeFantasia").value("Farmácia Atualizada"))
                .andExpect(jsonPath("$.whatsapp").isEmpty())
                .andReturn();
        var atualizado = resposta(modificado);
        assertThat(atualizado.criadoEm()).isEqualTo(original.criadoEm());
        assertThat(atualizado.atualizadoEm()).isAfter(original.atualizadoEm());

        var consultado = mvc.perform(get(ROTA).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(resposta(consultado)).isEqualTo(atualizado);
        assertThat(totalCadastros()).isOne();
    }

    @Test
    void bancoRejeitaIdDiferenteDeUmERegistroDuplicado() throws Exception {
        salvar(cadastroValido()).andExpect(status().isCreated());

        assertThatThrownBy(() -> jdbc.update("UPDATE drogaria SET id = 2"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO drogaria SELECT * FROM drogaria"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(totalCadastros()).isOne();
    }

    @Test
    void gravacoesConcorrentesCriamSoUmRegistroEPreservamCriadoEm() throws Exception {
        var prontas = new CountDownLatch(2);
        var iniciar = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var primeira = executor.submit(() -> salvarConcorrente("Farmácia A", prontas, iniciar));
            var segunda = executor.submit(() -> salvarConcorrente("Farmácia B", prontas, iniciar));
            boolean ambasProntas = prontas.await(10, TimeUnit.SECONDS);
            iniciar.countDown();
            assertThat(ambasProntas).isTrue();

            var a = primeira.get(15, TimeUnit.SECONDS);
            var b = segunda.get(15, TimeUnit.SECONDS);
            assertThat(List.of(a.getResponse().getStatus(), b.getResponse().getStatus()))
                    .containsExactlyInAnyOrder(201, 200);
            var original = resposta(a.getResponse().getStatus() == 201 ? a : b);
            var atualizado = resposta(a.getResponse().getStatus() == 200 ? a : b);
            assertThat(atualizado.criadoEm()).isEqualTo(original.criadoEm());
            assertThat(atualizado.atualizadoEm()).isAfter(original.atualizadoEm());
            assertThat(atualizado.nomeFantasia()).isNotEqualTo(original.nomeFantasia());
            assertThat(totalCadastros()).isOne();
            assertThat(jdbc.queryForObject("SELECT nome_fantasia FROM drogaria", String.class))
                    .isEqualTo(atualizado.nomeFantasia());
        }
    }

    @ParameterizedTest
    @CsvSource({"04.252.011/0001-10, 04252011000110", "12.abc.345/01de-35, 12ABC34501DE35"})
    void aceitaCnpjValidoENormaliza(String informado, String esperado) throws Exception {
        salvar(cadastroValido().put("cnpj", informado))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cnpj").value(esperado));
    }

    @ParameterizedTest
    @ValueSource(strings = {"04.252.011/0001-11", "12.ABC.345/01DE-34", "12ABC34501DE3X", "00000000000000"})
    void rejeitaCnpjInvalido(String invalido) throws Exception {
        salvar(cadastroValido().put("cnpj", invalido))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos[0]").value("cnpj"));
        assertThat(totalCadastros()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "razaoSocial, ''", "logradouro, ''", "numero, ''", "bairro, ''", "municipio, ''",
            "uf, XX", "cep, 6000A-000", "telefone, 85abc", "whatsapp, 123",
            "email, invalido", "fusoHorario, America/Inexistente", "fusoHorario, +03:00"
    })
    void rejeitaDadosCadastraisInvalidos(String campo, String valor) throws Exception {
        salvar(cadastroValido().put(campo, valor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos[0]").value(campo));
        assertThat(totalCadastros()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[{\"inicio\":\"08:00\",\"fim\":\"12:00\"},{\"inicio\":\"11:00\",\"fim\":\"13:00\"}]",
            "[{\"inicio\":\"23:00\",\"fim\":\"02:00\"}]",
            "[{\"inicio\":\"24:00\",\"fim\":\"24:00\"}]",
            "[{\"inicio\":\"08:00\",\"fim\":\"12:99\"}]",
            "[null]"
    })
    void rejeitaIntervalosInvalidos(String periodos) throws Exception {
        var entrada = cadastroValido();
        ((ObjectNode) entrada.get("horarioFuncionamento")).set("SEGUNDA", json.readTree(periodos));

        salvar(entrada)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos[0]").value("horarioFuncionamento.SEGUNDA"));
        assertThat(totalCadastros()).isZero();
    }

    @Test
    void exigeTodosOsDiasDaSemana() throws Exception {
        var entrada = cadastroValido();
        ((ObjectNode) entrada.get("horarioFuncionamento")).remove("DOMINGO");

        salvar(entrada)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos[0]").value("horarioFuncionamento"));
    }

    @Test
    void aceitaAberturaIninterruptaEAteMeiaNoite() throws Exception {
        var entrada = cadastroValido();
        ((ObjectNode) entrada.get("horarioFuncionamento"))
                .set("SABADO", json.readTree("[{\"inicio\":\"00:00\",\"fim\":\"24:00\"}]"));

        salvar(entrada)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.horarioFuncionamento.SABADO[0].fim").value("24:00"));
    }

    @Test
    void rejeitaGetEPutAnonimos() throws Exception {
        mvc.perform(get(ROTA)).andExpect(status().isUnauthorized());
        mvc.perform(put(ROTA).contentType(MediaType.APPLICATION_JSON).content(cadastroValido().toString()))
                .andExpect(status().isUnauthorized());
        assertThat(totalCadastros()).isZero();
    }

    @Test
    void rejeitaGetEPutDeUsuarioSemAdmin() throws Exception {
        mvc.perform(get(ROTA).with(user("operador").roles("USER")))
                .andExpect(status().isForbidden());
        mvc.perform(put(ROTA).with(user("operador").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON).content(cadastroValido().toString()))
                .andExpect(status().isForbidden());
        assertThat(totalCadastros()).isZero();
    }

    @Test
    void errosDeValidacaoNaoExpoemValoresOuDetalhesInternos() throws Exception {
        var invalido = salvar(cadastroValido().put("email", "valor-invalido-sensivel"))
                .andExpect(status().isBadRequest())
                .andReturn();
        var malformado = mvc.perform(put(ROTA).with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": detalhe-interno-sensivel}"))
                .andExpect(status().isBadRequest())
                .andReturn();

        assertThat(json.readTree(invalido.getResponse().getContentAsByteArray())).isEqualTo(
                json.readTree("{\"mensagem\":\"Campos inválidos.\",\"campos\":[\"email\"]}"));
        assertThat(json.readTree(malformado.getResponse().getContentAsByteArray())).isEqualTo(
                json.readTree("{\"mensagem\":\"Corpo da requisição inválido.\",\"campos\":[]}"));
        assertThat(totalCadastros()).isZero();
    }

    private Long totalCadastros() {
        return jdbc.queryForObject("SELECT count(*) FROM drogaria", Long.class);
    }

    private DrogariaRespostaDTO resposta(MvcResult resultado) {
        return json.readValue(resultado.getResponse().getContentAsByteArray(), DrogariaRespostaDTO.class);
    }

    private ResultActions salvar(ObjectNode entrada) throws Exception {
        return mvc.perform(put(ROTA).with(user("admin").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(entrada.toString()));
    }

    private MvcResult salvarConcorrente(String nome, CountDownLatch prontas, CountDownLatch iniciar) throws Exception {
        var entrada = cadastroValido().put("nomeFantasia", nome);
        prontas.countDown();
        if (!iniciar.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Tempo para iniciar a gravação concorrente excedido.");
        }
        return salvar(entrada).andReturn();
    }

    private ObjectNode cadastroValido() {
        return (ObjectNode) json.valueToTree(Map.ofEntries(
                Map.entry("razaoSocial", "Farmácia Exemplo Ltda."),
                Map.entry("nomeFantasia", "Farmácia Exemplo"),
                Map.entry("cnpj", "04.252.011/0001-10"),
                Map.entry("logradouro", "Rua Exemplo"),
                Map.entry("numero", "S/N"),
                Map.entry("complemento", "Loja 1"),
                Map.entry("bairro", "Centro"),
                Map.entry("municipio", "Fortaleza"),
                Map.entry("uf", "ce"),
                Map.entry("cep", "60000-000"),
                Map.entry("telefone", "(85) 3333-4444"),
                Map.entry("whatsapp", "+55 (85) 99876-5432"),
                Map.entry("email", "contato@example.com"),
                Map.entry("fusoHorario", "America/Fortaleza"),
                Map.entry("horarioFuncionamento", json.readTree("""
                        {"SEGUNDA":[{"inicio":"08:00","fim":"18:00"}],"TERCA":[],"QUARTA":[],
                         "QUINTA":[],"SEXTA":[],"SABADO":[],"DOMINGO":[]}
                        """))));
    }
}
