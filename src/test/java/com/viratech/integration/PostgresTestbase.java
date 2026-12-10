package com.viratech.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base para testes de integracao executados contra o PostgreSQL real do
 * contenedor compartilhado, substituindo o H2 usado nos demais testes.
 *
 * Propriedades dinamicas tem precedencia sobre o application.yaml de teste,
 * entao aqui reativamos o Flyway e forcamos {@code ddl-auto=validate} com o
 * dialeto do PostgreSQL: assim cada teste prova que as migrations V1..V3
 * produzem um schema compativel com as entidades.
 */
@SpringBootTest
@ExtendWith(RequiresDockerCondition.class)
abstract class PostgresTestbase {

    @DynamicPropertySource
    static void postgresProps(DynamicPropertyRegistry registry) {
        PostgreSQLContainer<?> container = OrderlabPostgresContainer.get();
        registry.add("spring.datasource.url", container::getJdbcUrl);
        registry.add("spring.datasource.username", container::getUsername);
        registry.add("spring.datasource.password", container::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("orderlab.variant", () -> "A");
    }
}
