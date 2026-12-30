
package br.com.mcpfarma.importacao;

import br.com.mcpfarma.preco.Preco;
import br.com.mcpfarma.produto.Produto;
import br.com.mcpfarma.produto.ProdutoCadastroValidator;
import br.com.mcpfarma.produto.ProdutoPrecoEstoqueService;
import br.com.mcpfarma.produto.ProdutoRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

@Service
public class ProdutoImportacaoService {

    private final ProdutoRepository produtoRepository;
    private final ProdutoPrecoEstoqueService precoEstoque;

    public ProdutoImportacaoService(
            ProdutoRepository produtoRepository,
            ProdutoPrecoEstoqueService precoEstoque) {

        this.produtoRepository = produtoRepository;
        this.precoEstoque = precoEstoque;
    }

    @Transactional
    public boolean salvar(
            String ean,
            String nome,
            String apresentacao,
            BigDecimal valor,
            int quantidade) {

        if (!GtinValidator.isValid(ean)) {
            throw new DadosImportacaoInvalidosException(
                "EAN/GTIN inválido: formato ou dígito verificador incorreto."
            );
        }

        try {
            ProdutoCadastroValidator.validarNomeEApresentacao(nome, apresentacao);
            Preco.validarValor(valor);
            ProdutoPrecoEstoqueService.validarQuantidade(quantidade);
        } catch (IllegalArgumentException erro) {
            throw new DadosImportacaoInvalidosException(erro.getMessage());
        }

        Optional<Produto> existente = produtoRepository.buscarPorEanParaEdicao(ean);

        boolean cadastrado = existente.isEmpty();

        Produto produto = existente.orElseGet(
            () -> new Produto(null, ean, nome, apresentacao)
        );

        if (!cadastrado) {
            produto.atualizarDados(nome, apresentacao);
        }
        gravar(produto, valor, quantidade);
        return cadastrado;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean atualizarExistente(String ean, String nome, String apresentacao, BigDecimal valor, int quantidade) {
        Optional<Produto> existente = produtoRepository.buscarPorEanParaEdicao(ean);
        if (existente.isEmpty()) {
            return false;
        }
        Produto produto = existente.get();
        produto.atualizarDados(nome, apresentacao);
        gravar(produto, valor, quantidade);
        return true;
    }

    private void gravar(Produto produto, BigDecimal valor, int quantidade) {
        produto = produtoRepository.save(produto);

        precoEstoque.atualizarPreco(produto, valor);
        precoEstoque.atualizarEstoque(produto, quantidade);
    }
}
