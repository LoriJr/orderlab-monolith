package com.viratech.integration;

import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Contenedor PostgreSQL compartilhado pelos testes de integracao que exigem o
 * mesmo motor usado no experimento (docker-compose usa postgres:18).
 *
 * Padrao singleton: o contenedor e iniciado uma unica vez por JVM e reaproveitado
 * por todas as classes que estendem {@link PostgresTestbase}, reduzindo o custo
 * de subir/derrubar o banco por classe.
 */
public final class OrderlabPostgresContainer {

    private static final PostgreSQLContainer<?> CONTAINER =
            new PostgreSQLContainer<>("postgres:18")
                    .withDatabaseName("orderlab_test")
                    .withUsername("test")
                    .withPassword("test");

    static {
        CONTAINER.start();
    }

    private OrderlabPostgresContainer() {
    }

    public static PostgreSQLContainer<?> get() {
        return CONTAINER;
    }
}
