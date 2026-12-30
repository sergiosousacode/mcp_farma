package br.com.mcpfarma.produto;

import br.com.mcpfarma.preco.PrecoRepository;
import br.com.mcpfarma.produto.dto.PrecoAdminDTO;
import br.com.mcpfarma.produto.dto.PrecoAdminPaginaDTO;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
class ProdutoAdminPrecoService {

    private final ProdutoRepository produtos;
    private final PrecoRepository precos;
    private final ProdutoPrecoEstoqueService precoEstoque;

    ProdutoAdminPrecoService(
            ProdutoRepository produtos, PrecoRepository precos, ProdutoPrecoEstoqueService precoEstoque) {
        this.produtos = produtos;
        this.precos = precos;
        this.precoEstoque = precoEstoque;
    }

    public Optional<PrecoAdminDTO> buscarVigente(long id) {
        return precos.findFirstByProdutoIdOrderByRegistradoEmDescIdDesc(id).map(PrecoAdminDTO::de);
    }

    public Optional<PrecoAdminPaginaDTO> buscarHistorico(long id, PageRequest paginacao) {
        if (!produtos.existsById(id)) {
            return Optional.empty();
        }

        var resultado = precos.findByProdutoIdOrderByRegistradoEmDescIdDesc(id, paginacao)
                .map(PrecoAdminDTO::de);
        return Optional.of(new PrecoAdminPaginaDTO(
                resultado.getContent(), resultado.getNumber(), resultado.getSize(),
                resultado.getTotalElements(), resultado.getTotalPages()));
    }

    @Transactional
    public Optional<PrecoAdminDTO> atualizar(long id, BigDecimal valor) {
        return produtos.buscarParaEdicao(id)
                .map(produto -> PrecoAdminDTO.de(precoEstoque.atualizarPreco(produto, valor)));
    }
}
