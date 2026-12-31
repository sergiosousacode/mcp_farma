package br.com.mcpfarma.promocao;

import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record PromocaoDTO(
        Long id,
        Long produtoId,
        BigDecimal precoPromocional,
        @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime inicio,
        @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime fim,
        boolean ativa) {

    static PromocaoDTO de(Promocao promocao) {
        return new PromocaoDTO(promocao.getId(), promocao.getProduto().getId(), promocao.getPrecoPromocional(),
                Promocao.normalizarInstante(promocao.getInicio()), Promocao.normalizarInstante(promocao.getFim()),
                promocao.isAtiva());
    }

    public record Cadastro(
            @JsonDeserialize(using = PromocaoJson.Decimal.class) BigDecimal precoPromocional,
            @JsonDeserialize(using = PromocaoJson.DataComFuso.class) OffsetDateTime inicio,
            @JsonDeserialize(using = PromocaoJson.DataComFuso.class) OffsetDateTime fim,
            @JsonDeserialize(using = PromocaoJson.Booleano.class) Boolean ativa) {

        public Cadastro {
            if (ativa == null) {
                ativa = true;
            }
        }
    }

    public record Edicao(
            @JsonDeserialize(using = PromocaoJson.Decimal.class) BigDecimal precoPromocional,
            @JsonDeserialize(using = PromocaoJson.DataComFuso.class) OffsetDateTime inicio,
            @JsonDeserialize(using = PromocaoJson.DataComFuso.class) OffsetDateTime fim) {
    }

    public record Estado(@JsonDeserialize(using = PromocaoJson.Booleano.class) Boolean ativa) {
    }

    public record Pagina(List<PromocaoDTO> items, int page, int size, long totalElements, int totalPages) {
    }

    public record Erro(String codigo, String mensagem) {
    }
}
