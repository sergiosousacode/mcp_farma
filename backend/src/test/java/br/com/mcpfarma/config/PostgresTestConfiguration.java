package br.com.mcpfarma.config;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.flyway.autoconfigure.FlywayConnectionDetails;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.util.UUID;

@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfiguration {

    private static final String BANCO_TESTE = "mcp_farma_test";
    private static final String VALIDACAO = "validarConexaoPostgresTeste";
    private static final long LIMITE_MEMORIA = 512L * 1024 * 1024;

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresTeste() {
        return new PostgreSQLContainer("postgres:16.14")
                .withDatabaseName(BANCO_TESTE)
                .withUsername("mcp_farma_test")
                .withPassword(UUID.randomUUID().toString())
                .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig()
                        .withMemory(LIMITE_MEMORIA)
                        .withPortBindings(new PortBinding(
                                Ports.Binding.bindIp("127.0.0.1"), ExposedPort.tcp(5432))));
    }

    @Bean
    static BeanFactoryPostProcessor exigirValidacaoAntesDeCriarConexoes(Environment environment) {
        return factory -> {
            Binder propriedades = Binder.get(environment);
            for (String propriedade : new String[]{
                    "spring.datasource.type",
                    "spring.datasource.jndi-name",
                    "spring.datasource.hikari.jdbc-url",
                    "spring.datasource.hikari.data-source-class-name",
                    "spring.datasource.hikari.data-source-jndi-name"
            }) {
                if (propriedades.bind(propriedade, String.class).isBound()) {
                    throw new IllegalStateException("Roteamento de DataSource incompatível com testes: " + propriedade);
                }
            }

            for (Class<?> tipo : new Class<?>[]{DataSource.class, Flyway.class}) {
                for (String nome : factory.getBeanNamesForType(tipo, true, false)) {
                    BeanDefinition definicao = factory.getBeanDefinition(nome);
                    definicao.setDependsOn(StringUtils.addStringToArray(definicao.getDependsOn(), VALIDACAO));
                }
            }
        };
    }

    @Bean(VALIDACAO)
    InitializingBean validarConexaoPostgresTeste(
            PostgreSQLContainer postgres,
            JdbcConnectionDetails jdbc,
            FlywayConnectionDetails flyway) {
        return () -> {
            if (!postgres.isRunning()
                    || !BANCO_TESTE.equals(postgres.getDatabaseName())
                    || !postgres.getJdbcUrl().equals(jdbc.getJdbcUrl())
                    || !postgres.getJdbcUrl().equals(flyway.getJdbcUrl())) {
                throw new IllegalStateException("JDBC e Flyway devem usar o PostgreSQL temporário de testes.");
            }
        };
    }
}
