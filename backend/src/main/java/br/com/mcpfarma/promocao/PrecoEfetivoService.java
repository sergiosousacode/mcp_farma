package br.com.mcpfarma.promocao;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class PrecoEfetivoService {

    private final PromocaoRepository promocoes;
    private final Clock clock;

    public PrecoEfetivoService(PromocaoRepository promocoes, Clock clock) {
        this.promocoes = promocoes;
        this.clock = clock;
    }

    /**
     * Retorna vazio para produto inexistente. Para produto sem preço-base, os preços são nulos.
     */
    public Optional<Resultado> consultar(long produtoId) {
        OffsetDateTime instante = Promocao.normalizarInstante(OffsetDateTime.now(clock));
        // Uma única consulta mantém estado, preço-base e promoção no mesmo snapshot.
        return promocoes.consultarPrecos(produtoId, instante).map(PrecoEfetivoService::determinarPreco);
    }

    private static Resultado determinarPreco(PromocaoRepository.LeituraPrecos leitura) {
        BigDecimal precoBase = leitura.getPrecoBase();
        BigDecimal precoPromocional = leitura.getPrecoPromocional();
        if (leitura.getProdutoAtivo() && precoBase != null && precoPromocional != null
                && precoBase.compareTo(precoPromocional) > 0) {
            return new Resultado(precoBase, precoPromocional, leitura.getPromocaoId());
        }
        return new Resultado(precoBase, precoBase, null);
    }

    public record Resultado(BigDecimal precoBase, BigDecimal precoEfetivo, Long promocaoAplicadaId) {
    }
}
