package com.viratech.integration;

import com.viratech.dtos.CreateOrderRequest;
import com.viratech.dtos.OrderCreationResult;
import com.viratech.dtos.OrderItemRequest;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.repositories.OrderRepository;
import com.viratech.services.OrderCreationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cobre o que os testes em H2 nunca exercitam: as migrations Flyway sobre o
 * PostgreSQL real e a compatibilidade entre schema e entidades.
 *
 * O contexto sobe com {@code ddl-auto=validate}; portanto a propria subida da
 * aplicacao ja falha se V1__orders / V2__order_items / V3__notification_tasks
 * divergirem das entidades JPA. O smoke de escrita/leitura confirma que o schema
 * resultante e utilizavel no motor do experimento.
 */
@DisplayName("Migrations Flyway aplicadas sobre PostgreSQL 18 (validate)")
class PostgresMigrationsTest extends PostgresTestbase {

    @Autowired private OrderCreationService orderCreationService;
    @Autowired private OrderRepository orderRepository;
    @Autowired private NotificationTaskRepository taskRepository;

    @Test
    @DisplayName("contexto sobe com validate e o schema das migrations aceita escrita/leitura")
    void contextBootsWithValidateAgainstMigratedSchema() {
        long ordersBefore = orderRepository.count();
        long tasksBefore = taskRepository.count();

        var request = new CreateOrderRequest("Mig Buyer", "mig@test.com",
                List.of(new OrderItemRequest("Widget", 2, new BigDecimal("25.00"))));

        OrderCreationResult result = orderCreationService.createOrder(request);

        assertThat(result.order().id()).isNotNull();
        assertThat(result.notificationTaskId()).isNotNull();
        assertThat(orderRepository.count()).isEqualTo(ordersBefore + 1);
        assertThat(taskRepository.count()).isEqualTo(tasksBefore + 1);
    }
}
