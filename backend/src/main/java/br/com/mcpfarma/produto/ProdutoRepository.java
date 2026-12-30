
package br.com.mcpfarma.produto;

import br.com.mcpfarma.produto.dto.ProdutoDivulgavelDTO;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProdutoRepository extends JpaRepository<Produto, Long> {

    @Query("""
            select p from Produto p
            where (cast(:nome as String) is null or locate(lower(cast(:nome as String)), lower(p.nome)) > 0)
              and (:ean is null or p.ean = :ean)
              and (:codigoInterno is null or p.codigoInterno = :codigoInterno)
              and (:ativo is null or p.ativo = :ativo)
              and (:publicavel is null or p.publicavel = :publicavel)
            """)
    Page<Produto> buscarAdministrativos(
            @Param("nome") String nome,
            @Param("ean") String ean,
            @Param("codigoInterno") String codigoInterno,
            @Param("ativo") Boolean ativo,
            @Param("publicavel") Boolean publicavel,
            Pageable paginacao);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Produto p where p.id = :id")
    Optional<Produto> buscarParaEdicao(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Produto p where p.ean = :ean")
    Optional<Produto> buscarPorEanParaEdicao(@Param("ean") String ean);

    // Pesquisa produtos ativos pelo nome
    List<Produto> findTop50ByNomeContainingIgnoreCaseAndAtivoTrueOrderByNomeAsc(
            String nome
    );

    // Lista produtos ativos com paginação
    Page<Produto> findByAtivoTrue(Pageable pageable);

    // Pesquisa pelo código de barras EAN
    Optional<Produto> findByEan(String ean);

    // Pesquisa pelo código interno da drogaria
    Optional<Produto> findByCodigoInterno(String codigoInterno);

    // Lista produtos ativos e autorizados para publicação
    Page<Produto> findByAtivoTrueAndPublicavelTrue(Pageable pageable);

    List<ProdutoDivulgavelDTO> findTop20ByNomeContainingIgnoreCaseAndAtivoTrueAndPublicavelTrueOrderByNomeAscIdAsc(
            String nome
    );
}
