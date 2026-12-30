
package br.com.mcpfarma.preco;

import br.com.mcpfarma.produto.Produto;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

@Entity
@Table(name = "preco")
public class Preco {

    private static final BigDecimal PRECO_MAXIMO = new BigDecimal("9999999999.99");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    private Produto produto;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(name = "registrado_em", nullable = false, updatable = false)
    private OffsetDateTime registradoEm;

    protected Preco() {
    }

    public Preco(Produto produto, BigDecimal valor) {
        this(produto, valor, OffsetDateTime.now(ZoneOffset.UTC));
    }

    public Preco(Produto produto, BigDecimal valor, OffsetDateTime registradoEm) {
        if (produto == null) {
            throw new IllegalArgumentException(
                "Produto é obrigatório."
            );
        }

        validarValor(valor);
        this.produto = produto;
        this.valor = valor;
        this.registradoEm = Objects.requireNonNull(registradoEm);
    }

    public static void validarValor(BigDecimal valor) {
        if (valor == null || valor.signum() < 0
                || valor.scale() > 2 || valor.compareTo(PRECO_MAXIMO) > 0) {
            throw new IllegalArgumentException(
                "Preço inválido."
            );
        }
    }

    public Long getId() {
        return id;
    }

    public Produto getProduto() {
        return produto;
    }

    public BigDecimal getValor() {
        return valor;
    }

    public OffsetDateTime getRegistradoEm() {
        return registradoEm;
    }
}
