package br.com.mcpfarma.drogaria;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record DrogariaRespostaDTO(
        short id,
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
        Map<String, List<Drogaria.Intervalo>> horarioFuncionamento,
        String fusoHorario,
        OffsetDateTime criadoEm,
        OffsetDateTime atualizadoEm) {

    static DrogariaRespostaDTO de(Drogaria drogaria) {
        var cadastro = drogaria.cadastro();
        return new DrogariaRespostaDTO(
                drogaria.id(), cadastro.razaoSocial(), cadastro.nomeFantasia(), cadastro.cnpj(),
                cadastro.logradouro(), cadastro.numero(), cadastro.complemento(), cadastro.bairro(),
                cadastro.municipio(), cadastro.uf(), cadastro.cep(), cadastro.telefone(), cadastro.whatsapp(),
                cadastro.email(), cadastro.horarioFuncionamento(), cadastro.fusoHorario(),
                drogaria.criadoEm(), drogaria.atualizadoEm());
    }
}
