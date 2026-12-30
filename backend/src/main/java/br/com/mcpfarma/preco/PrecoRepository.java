package br.com.mcpfarma.preco;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PrecoRepository extends JpaRepository<Preco, Long> {

    Optional<Preco> findFirstByProdutoIdOrderByRegistradoEmDescIdDesc(
        Long produtoId
    );

    Page<Preco> findByProdutoIdOrderByRegistradoEmDescIdDesc(Long produtoId, Pageable paginacao);
}
