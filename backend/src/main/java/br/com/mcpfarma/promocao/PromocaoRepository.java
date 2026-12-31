package br.com.mcpfarma.promocao;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;

public interface PromocaoRepository extends JpaRepository<Promocao, Long> {

    Page<Promocao> findByProdutoIdOrderByInicioDescIdDesc(Long produtoId, Pageable paginacao);

    Optional<Promocao> findByIdAndProdutoId(Long id, Long produtoId);

    @Query("""
            select p from Promocao p
            where p.produto.id = :produtoId and p.ativa = true
              and p.inicio <= :instante and p.fim > :instante
            """)
    Optional<Promocao> buscarVigente(@Param("produtoId") long produtoId, @Param("instante") OffsetDateTime instante);

    @Query("""
            select count(p) > 0 from Promocao p
            where p.produto.id = :produtoId and p.ativa = true
              and p.inicio < :fim and p.fim > :inicio
              and (:ignorarId is null or p.id <> :ignorarId)
            """)
    boolean existeSobreposicao(
            @Param("produtoId") long produtoId,
            @Param("inicio") OffsetDateTime inicio,
            @Param("fim") OffsetDateTime fim,
            @Param("ignorarId") Long ignorarId);

    @Query(value = """
            select produto.ativo as "produtoAtivo", base.valor as "precoBase",
                   vigente.id as "promocaoId", vigente.preco_promocional as "precoPromocional"
            from produto
            left join lateral (
                select preco.valor
                from preco
                where preco.produto_id = produto.id
                order by preco.registrado_em desc, preco.id desc
                limit 1
            ) base on true
            left join promocao vigente on vigente.produto_id = produto.id and vigente.ativa
                and tstzrange(vigente.inicio, vigente.fim, '[)') @> cast(:instante as timestamptz)
            where produto.id = :produtoId
            """, nativeQuery = true)
    Optional<LeituraPrecos> consultarPrecos(
            @Param("produtoId") long produtoId, @Param("instante") OffsetDateTime instante);

    interface LeituraPrecos {

        boolean getProdutoAtivo();

        BigDecimal getPrecoBase();

        Long getPromocaoId();

        BigDecimal getPrecoPromocional();
    }
}
