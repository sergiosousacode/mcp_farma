package br.com.mcpfarma.produto;

import br.com.mcpfarma.estoque.EstoqueRepository;
import br.com.mcpfarma.produto.dto.EstoqueAdminDTO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@Transactional(readOnly = true)
class ProdutoAdminEstoqueService {

    private final ProdutoRepository produtos;
    private final EstoqueRepository estoques;
    private final ProdutoPrecoEstoqueService precoEstoque;

    ProdutoAdminEstoqueService(
            ProdutoRepository produtos, EstoqueRepository estoques, ProdutoPrecoEstoqueService precoEstoque) {
        this.produtos = produtos;
        this.estoques = estoques;
        this.precoEstoque = precoEstoque;
    }

    public Optional<EstoqueAdminDTO> buscar(long id) {
        return estoques.findById(id).map(EstoqueAdminDTO::de);
    }

    @Transactional
    public Optional<EstoqueAdminDTO> atualizar(long id, int quantidade) {
        return produtos.buscarParaEdicao(id).map(produto -> {
            var estoque = precoEstoque.atualizarEstoque(produto, quantidade);
            // O flush executa o callback que define atualizadoEm antes de montar a resposta.
            estoques.flush();
            return EstoqueAdminDTO.de(estoque);
        });
    }
}
