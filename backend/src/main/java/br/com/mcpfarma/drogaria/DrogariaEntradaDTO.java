package br.com.mcpfarma.drogaria;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

public record DrogariaEntradaDTO(
        @NotBlank @Size(max = 200) String razaoSocial,
        @NotBlank @Size(max = 150) String nomeFantasia,
        @NotBlank @Size(max = 18) String cnpj,
        @NotBlank @Size(max = 200) String logradouro,
        @NotBlank @Size(max = 20) String numero,
        @Size(max = 120) String complemento,
        @NotBlank @Size(max = 100) String bairro,
        @NotBlank @Size(max = 100) String municipio,
        @NotBlank @Size(max = 2) String uf,
        @NotBlank @Size(max = 9) String cep,
        @NotBlank @Size(max = 32) String telefone,
        @Size(max = 32) String whatsapp,
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull Map<String, List<Drogaria.Intervalo>> horarioFuncionamento,
        @NotBlank @Size(max = 64) String fusoHorario) {
}
