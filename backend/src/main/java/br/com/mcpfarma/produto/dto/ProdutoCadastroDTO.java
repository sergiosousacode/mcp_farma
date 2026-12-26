package br.com.mcpfarma.produto.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

public final class ProdutoCadastroDTO {

    @JsonProperty private String codigoInterno;
    @JsonProperty private String nome;
    @JsonProperty private String apresentacao;
    @JsonProperty private String principioAtivo;
    @JsonProperty private String concentracao;
    @JsonProperty private String fabricante;
    @JsonProperty private String registroMs;
    @JsonProperty private Boolean sujeitoPrescricao;
    private String ean;
    private boolean eanInformado;

    @JsonSetter(value = "ean", nulls = Nulls.SET)
    public void informarEan(String ean) {
        this.ean = ean;
        this.eanInformado = true;
    }

    public String codigoInterno() {
        return codigoInterno;
    }

    public String ean() {
        return ean;
    }

    public boolean eanInformado() {
        return eanInformado;
    }

    public String nome() {
        return nome;
    }

    public String apresentacao() {
        return apresentacao;
    }

    public String principioAtivo() {
        return principioAtivo;
    }

    public String concentracao() {
        return concentracao;
    }

    public String fabricante() {
        return fabricante;
    }

    public String registroMs() {
        return registroMs;
    }

    public boolean sujeitoPrescricao() {
        return Boolean.TRUE.equals(sujeitoPrescricao);
    }
}
