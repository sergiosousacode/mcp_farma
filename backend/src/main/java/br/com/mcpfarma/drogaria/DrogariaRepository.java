package br.com.mcpfarma.drogaria;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
class DrogariaRepository {

    private static final String CAMPOS_CADASTRO = """
            razao_social, nome_fantasia, cnpj, logradouro, numero, complemento, bairro, municipio,
            uf, cep, telefone, whatsapp, email, horario_funcionamento, fuso_horario
            """;
    private static final String VALORES_CADASTRO = """
            :razaoSocial, :nomeFantasia, :cnpj, :logradouro, :numero, :complemento, :bairro, :municipio,
            :uf, :cep, :telefone, :whatsapp, :email, CAST(:horarioFuncionamento AS jsonb), :fusoHorario
            """;
    private static final String CAMPOS_DROGARIA = "id, " + CAMPOS_CADASTRO + ", criado_em, atualizado_em";
    private static final TypeReference<Map<String, List<Drogaria.Intervalo>>> TIPO_HORARIO =
            new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    DrogariaRepository(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    Optional<Drogaria> buscar() {
        return jdbc.sql("SELECT " + CAMPOS_DROGARIA + " FROM drogaria WHERE id = 1")
                .query(this::mapear)
                .optional();
    }

    Optional<Drogaria> inserir(Drogaria.Cadastro cadastro) {
        return preparar("""
                INSERT INTO drogaria (%s) VALUES (%s)
                ON CONFLICT (id) DO NOTHING
                RETURNING %s
                """.formatted(CAMPOS_CADASTRO, VALORES_CADASTRO, CAMPOS_DROGARIA), cadastro)
                .query(this::mapear)
                .optional();
    }

    Drogaria atualizar(Drogaria.Cadastro cadastro) {
        return preparar("""
                UPDATE drogaria
                SET (%s) = (%s), atualizado_em = clock_timestamp()
                WHERE id = 1
                RETURNING %s
                """.formatted(CAMPOS_CADASTRO, VALORES_CADASTRO, CAMPOS_DROGARIA), cadastro)
                .query(this::mapear)
                .single();
    }

    private JdbcClient.StatementSpec preparar(String sql, Drogaria.Cadastro cadastro) {
        return jdbc.sql(sql)
                .param("razaoSocial", cadastro.razaoSocial())
                .param("nomeFantasia", cadastro.nomeFantasia())
                .param("cnpj", cadastro.cnpj())
                .param("logradouro", cadastro.logradouro())
                .param("numero", cadastro.numero())
                .param("complemento", cadastro.complemento(), Types.VARCHAR)
                .param("bairro", cadastro.bairro())
                .param("municipio", cadastro.municipio())
                .param("uf", cadastro.uf())
                .param("cep", cadastro.cep())
                .param("telefone", cadastro.telefone())
                .param("whatsapp", cadastro.whatsapp(), Types.VARCHAR)
                .param("email", cadastro.email())
                .param("horarioFuncionamento", json.writeValueAsString(cadastro.horarioFuncionamento()))
                .param("fusoHorario", cadastro.fusoHorario());
    }

    private Drogaria mapear(ResultSet linha, int numeroLinha) throws SQLException {
        var cadastro = new Drogaria.Cadastro(
                linha.getString("razao_social"), linha.getString("nome_fantasia"), linha.getString("cnpj"),
                linha.getString("logradouro"), linha.getString("numero"), linha.getString("complemento"),
                linha.getString("bairro"), linha.getString("municipio"), linha.getString("uf"),
                linha.getString("cep"), linha.getString("telefone"), linha.getString("whatsapp"),
                linha.getString("email"), json.readValue(linha.getString("horario_funcionamento"), TIPO_HORARIO),
                linha.getString("fuso_horario"));
        return new Drogaria(linha.getShort("id"), cadastro,
                linha.getObject("criado_em", OffsetDateTime.class),
                linha.getObject("atualizado_em", OffsetDateTime.class));
    }
}
