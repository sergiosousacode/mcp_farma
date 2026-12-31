package br.com.mcpfarma.promocao;

import br.com.mcpfarma.config.PostgresTestConfiguration;
import br.com.mcpfarma.produto.Produto;
import br.com.mcpfarma.produto.ProdutoRepository;
import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NON_TEST)
@ActiveProfiles("test")
@Import(PostgresTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PromocaoRepositoryIntegrationTest {

    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2030-01-01T09:00:00-03:00");
    private static final String RESTRICAO = "promocao_ativa_sem_sobreposicao";

    @Autowired
    private ProdutoRepository produtos;

    @Autowired
    private PromocaoRepository promocoes;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @BeforeAll
    static void confirmarBancoMigrado(@Autowired JdbcTemplate jdbc, @Autowired Flyway flyway) {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("mcp_farma_test");
        assertThat(jdbc.queryForObject("SHOW server_version_num", Integer.class)).isBetween(160000, 169999);
        assertThat(flyway.info().current().getScript()).isEqualTo("V3__prevent_overlapping_promotions.sql");
        flyway.validate();
    }

    @Test
    void mapeiaCamposEPaginaApenasPromocoesDoProduto() {
        Produto produto = produto("PAGINA");
        Produto outro = produto("OUTRO");
        Promocao antiga = salvar(produto, INICIO, INICIO.plusHours(1), true);
        Promocao recente = salvar(produto, INICIO.plusHours(1), INICIO.plusHours(2), true);
        Promocao inativa = salvar(produto, recente.getInicio(), recente.getFim(), false);
        salvar(outro, INICIO, INICIO.plusHours(2), true);
        entityManager.clear();

        var primeiraPagina = promocoes.findByProdutoIdOrderByInicioDescIdDesc(produto.getId(), PageRequest.of(0, 2));
        assertThat(primeiraPagina.getTotalElements()).isEqualTo(3);
        assertThat(primeiraPagina.getContent()).extracting(Promocao::getId).containsExactly(inativa.getId(), recente.getId());
        assertThat(promocoes.findByProdutoIdOrderByInicioDescIdDesc(produto.getId(), PageRequest.of(1, 2)).getContent())
                .extracting(Promocao::getId).containsExactly(antiga.getId());
        assertThat(promocoes.findByIdAndProdutoId(recente.getId(), outro.getId())).isEmpty();
        var recuperada = promocoes.findByIdAndProdutoId(recente.getId(), produto.getId()).orElseThrow();
        assertThat(recuperada.getProduto().getId()).isEqualTo(produto.getId());
        assertThat(recuperada.getPrecoPromocional()).isEqualByComparingTo("9.50");
        assertThat(recuperada.getInicio().toInstant()).isEqualTo(INICIO.plusHours(1).toInstant());
        assertThat(recuperada.getFim().toInstant()).isEqualTo(INICIO.plusHours(2).toInstant());
        assertThat(recuperada.isAtiva()).isTrue();
    }

    @Test
    void admitePeriodosAdjacentesComVigenciaSemiaberta() {
        Produto produto = produto("ADJACENTES");
        OffsetDateTime limite = INICIO.plusHours(1);
        Promocao primeira = salvar(produto, INICIO, limite, true);
        assertThat(promocoes.existeSobreposicao(produto.getId(), limite, limite.plusHours(1), null)).isFalse();
        Promocao segunda = salvar(produto, limite, limite.plusHours(1), true);

        assertThat(promocoes.buscarVigente(produto.getId(), INICIO.minusNanos(1000))).isEmpty();
        assertThat(promocoes.buscarVigente(produto.getId(), INICIO)).hasValueSatisfying(
                vigente -> assertThat(vigente.getId()).isEqualTo(primeira.getId()));
        assertThat(promocoes.buscarVigente(produto.getId(), limite)).hasValueSatisfying(
                vigente -> assertThat(vigente.getId()).isEqualTo(segunda.getId()));
        assertThat(promocoes.buscarVigente(produto.getId(), segunda.getFim())).isEmpty();
    }

    @Test
    void proibeSobreposicaoDePromocoesAtivasDoMesmoProduto() {
        Produto produto = produto("SOBREPOSICAO");
        Promocao primeira = salvar(produto, INICIO, INICIO.plusHours(1), true);
        OffsetDateTime inicioSobreposto = INICIO.plusMinutes(30);
        OffsetDateTime fimSobreposto = INICIO.plusHours(2);
        assertThat(promocoes.existeSobreposicao(produto.getId(), inicioSobreposto, fimSobreposto, null)).isTrue();
        assertThat(promocoes.existeSobreposicao(produto.getId(), inicioSobreposto, fimSobreposto, primeira.getId()))
                .isFalse();

        assertThatThrownBy(() -> salvar(produto, inicioSobreposto, fimSobreposto, true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().isInstanceOfSatisfying(PSQLException.class, PromocaoRepositoryIntegrationTest::exclusao);
    }

    @Test
    void permiteSobreposicaoInativaEValidaQuandoReativa() {
        Produto produto = produto("INATIVA");
        Promocao inativa = salvar(produto, INICIO, INICIO.plusHours(1), false);
        assertThat(promocoes.buscarVigente(produto.getId(), INICIO)).isEmpty();
        assertThat(promocoes.existeSobreposicao(produto.getId(), INICIO, inativa.getFim(), null)).isFalse();
        salvar(produto, INICIO, inativa.getFim(), true);

        inativa.atualizarEstado(true);
        assertThatThrownBy(promocoes::flush)
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().isInstanceOfSatisfying(PSQLException.class, PromocaoRepositoryIntegrationTest::exclusao);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void upgradeFalhaEPreservaPromocoesLegadasConflitantes() {
        String schema = "promocoes_legadas";
        Flyway.configure().dataSource(dataSource).schemas(schema).target("2").load().migrate();
        long produtoId = jdbc.queryForObject("""
                INSERT INTO promocoes_legadas.produto (codigo_interno, nome, apresentacao)
                VALUES ('LEGADO', 'Produto', 'Caixa') RETURNING id
                """, Long.class);
        jdbc.update("""
                INSERT INTO promocoes_legadas.promocao (produto_id, preco_promocional, inicio, fim)
                VALUES (?, 8.00, ?, ?), (?, 9.00, ?, ?)
                """, produtoId, INICIO, INICIO.plusHours(2), produtoId, INICIO.plusHours(1), INICIO.plusHours(3));

        var upgrade = Flyway.configure().dataSource(dataSource).schemas(schema).load();
        assertThatThrownBy(upgrade::migrate).isInstanceOf(FlywayException.class)
                .rootCause().isInstanceOfSatisfying(PSQLException.class, PromocaoRepositoryIntegrationTest::exclusao);
        assertThat(jdbc.queryForList("""
                SELECT preco_promocional FROM promocoes_legadas.promocao WHERE ativa ORDER BY id
                """, BigDecimal.class)).containsExactly(new BigDecimal("8.00"), new BigDecimal("9.00"));
    }

    private Produto produto(String codigo) {
        return produtos.save(new Produto(codigo, null, "Produto", "Caixa"));
    }

    private Promocao salvar(Produto produto, OffsetDateTime inicio, OffsetDateTime fim, boolean ativa) {
        return promocoes.saveAndFlush(new Promocao(produto, new BigDecimal("9.50"), inicio, fim, ativa));
    }

    private static void exclusao(PSQLException erro) {
        assertThat(erro.getSQLState()).isEqualTo("23P01");
        assertThat(erro.getServerErrorMessage()).isNotNull();
        assertThat(erro.getServerErrorMessage().getConstraint()).isEqualTo(RESTRICAO);
    }
}
