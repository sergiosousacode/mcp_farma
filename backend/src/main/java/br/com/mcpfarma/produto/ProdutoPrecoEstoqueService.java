package br.com.mcpfarma.produto;

import br.com.mcpfarma.estoque.Estoque;
import br.com.mcpfarma.estoque.EstoqueRepository;
import br.com.mcpfarma.preco.Preco;
import br.com.mcpfarma.preco.PrecoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class ProdutoPrecoEstoqueService {

    private final PrecoRepository precos;
    private final EstoqueRepository estoques;

    public ProdutoPrecoEstoqueService(PrecoRepository precos, EstoqueRepository estoques) {
        this.precos = precos;
        this.estoques = estoques;
    }

    public static void validarQuantidade(int quantidade) {
        if (quantidade < 0) {
            throw new IllegalArgumentException("Estoque inválido.");
        }
    }

    // A transação chamadora deve ter bloqueado ou acabado de inserir o produto.
    public Preco atualizarPreco(Produto produto, BigDecimal valor) {
        Preco.validarValor(valor);
        Preco vigente = precos.findFirstByProdutoIdOrderByRegistradoEmDescIdDesc(produto.getId())
                .orElse(null);
        if (vigente != null && vigente.getValor().compareTo(valor) == 0) {
            return vigente;
        }

        OffsetDateTime registradoEm = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        // Se o relógio recuar, o novo ID desempata no horário do registro anterior.
        if (vigente != null && registradoEm.isBefore(vigente.getRegistradoEm())) {
            registradoEm = vigente.getRegistradoEm();
        }
        return precos.save(new Preco(produto, valor, registradoEm));
    }

    // A transação chamadora deve ter bloqueado ou acabado de inserir o produto.
    public Estoque atualizarEstoque(Produto produto, int quantidade) {
        validarQuantidade(quantidade);
        return estoques.findById(produto.getId())
                .map(estoque -> {
                    estoque.atualizarQuantidade(quantidade);
                    return estoque;
                })
                .orElseGet(() -> estoques.save(new Estoque(produto, quantidade)));
    }
}
