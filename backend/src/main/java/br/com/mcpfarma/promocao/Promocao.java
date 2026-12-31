package br.com.mcpfarma.promocao;

import br.com.mcpfarma.preco.Preco;
import br.com.mcpfarma.produto.Produto;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "promocao")
public class Promocao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "produto_id", nullable = false, updatable = false)
    private Produto produto;

    @Column(name = "preco_promocional", nullable = false, precision = 12, scale = 2)
    private BigDecimal precoPromocional;

    @Column(nullable = false)
    private OffsetDateTime inicio;

    @Column(nullable = false)
    private OffsetDateTime fim;

    @Column(nullable = false)
    private boolean ativa;

    protected Promocao() {
    }

    public Promocao(Produto produto, BigDecimal precoPromocional, OffsetDateTime inicio, OffsetDateTime fim,
            boolean ativa) {
        if (produto == null) {
            throw new IllegalArgumentException("Produto é obrigatório.");
        }
        atualizarDados(precoPromocional, inicio, fim);
        this.produto = produto;
        this.ativa = ativa;
    }

    public void atualizarDados(BigDecimal precoPromocional, OffsetDateTime inicio, OffsetDateTime fim) {
        validarDados(precoPromocional, inicio, fim);
        this.precoPromocional = precoPromocional;
        this.inicio = normalizarInstante(inicio);
        this.fim = normalizarInstante(fim);
    }

    static void validarDados(BigDecimal precoPromocional, OffsetDateTime inicio, OffsetDateTime fim) {
        Preco.validarValor(precoPromocional);
        if (inicio == null || fim == null) {
            throw new IllegalArgumentException("Início e fim são obrigatórios.");
        }
        if (!normalizarInstante(fim).isAfter(normalizarInstante(inicio))) {
            throw new IllegalArgumentException("O fim deve ser posterior ao início.");
        }
    }

    static OffsetDateTime normalizarInstante(OffsetDateTime instante) {
        return instante.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    }

    public void atualizarEstado(boolean ativa) {
        this.ativa = ativa;
    }

    public Long getId() {
        return id;
    }

    public Produto getProduto() {
        return produto;
    }

    public BigDecimal getPrecoPromocional() {
        return precoPromocional;
    }

    public OffsetDateTime getInicio() {
        return inicio;
    }

    public OffsetDateTime getFim() {
        return fim;
    }

    public boolean isAtiva() {
        return ativa;
    }
}
