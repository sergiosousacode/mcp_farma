package br.com.mcpfarma.drogaria;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record Drogaria(short id, Cadastro cadastro, OffsetDateTime criadoEm, OffsetDateTime atualizadoEm) {

    record Cadastro(
            String razaoSocial,
            String nomeFantasia,
            String cnpj,
            String logradouro,
            String numero,
            String complemento,
            String bairro,
            String municipio,
            String uf,
            String cep,
            String telefone,
            String whatsapp,
            String email,
            Map<String, List<Intervalo>> horarioFuncionamento,
            String fusoHorario) {
    }

    public record Intervalo(String inicio, String fim) {
    }
}
