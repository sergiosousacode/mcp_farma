package br.com.mcpfarma.produto;

import br.com.mcpfarma.produto.dto.ProdutoAdminDTO;
import br.com.mcpfarma.produto.dto.ProdutoAdminPaginaDTO;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@Transactional(readOnly = true)
class ProdutoAdminConsultaService {

    private static final Sort ORDENACAO = Sort.by("nome", "id");

    private final ProdutoRepository repository;

    ProdutoAdminConsultaService(ProdutoRepository repository) {
        this.repository = repository;
    }

    public ProdutoAdminPaginaDTO listar(
            String nome, String ean, String codigoInterno, Boolean ativo, Boolean publicavel, int page, int size) {
        var resultado = repository.buscarAdministrativos(
                        nome, ean, codigoInterno, ativo, publicavel, PageRequest.of(page, size, ORDENACAO))
                .map(ProdutoAdminDTO::de);
        return new ProdutoAdminPaginaDTO(
                resultado.getContent(), resultado.getNumber(), resultado.getSize(),
                resultado.getTotalElements(), resultado.getTotalPages());
    }

    public Optional<ProdutoAdminDTO> buscarPorId(long id) {
        return repository.findById(id).map(ProdutoAdminDTO::de);
    }
}
