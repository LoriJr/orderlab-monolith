package com.viratech.repositories;

import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import com.viratech.models.Order;
import com.viratech.models.OrderItem;
import com.viratech.specification.OrderSpecifications;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class OrderSpecificationsIntegrationTest {

    @Autowired private OrderRepository orderRepository;
    @Autowired private NotificationTaskRepository taskRepository;
    @Autowired private TestEntityManager entityManager;

    private Order persistOrder(String name, String email) {
        Order order = Order.builder().customerName(name).customerEmail(email)
                .totalAmount(new BigDecimal("10.00")).createdAt(Instant.now())
                .items(new ArrayList<>()).build();
        order.addItem(OrderItem.builder().description("X").quantity(1)
                .unitPrice(new BigDecimal("10.00")).build());
        return entityManager.persistAndFlush(order);
    }

    @Test
    @DisplayName("customerNameContains matches partial name case-insensitive")
    void customerNameContains_partial() {
        persistOrder("Alice Johnson", "alice@test.com");
        persistOrder("Bob Smith", "bob@test.com");
        persistOrder("Alicia Keys", "alicia@test.com");

        Page<Order> result = orderRepository.findAll(
                OrderSpecifications.customerNameContains("alic"), PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(2);
        assertThat(result.getContent()).extracting(Order::getCustomerName)
                .containsExactlyInAnyOrder("Alice Johnson", "Alicia Keys");
    }

    @Test
    @DisplayName("customerNameContains with null returns all orders")
    void customerNameContains_null() {
        persistOrder("Alice", "alice@test.com");
        persistOrder("Bob", "bob@test.com");

        Page<Order> result = orderRepository.findAll(
                OrderSpecifications.customerNameContains(null), PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(2);
    }

    @Test
    @DisplayName("customerNameContains with blank returns all orders")
    void customerNameContains_blank() {
        persistOrder("Alice", "alice@test.com");

        Page<Order> result = orderRepository.findAll(
                OrderSpecifications.customerNameContains("   "), PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    @DisplayName("hasNotificationStatus filters orders by task status")
    void hasNotificationStatus_filters() {
        Order o1 = persistOrder("Alice", "alice@test.com");
        Order o2 = persistOrder("Bob", "bob@test.com");

        entityManager.persistAndFlush(NotificationTask.builder()
                .orderId(o1.getId()).consumerEmail("alice@test.com").content("c")
                .status(NotificationStatus.COMPLETED).attempts(1)
                .createdAt(Instant.now()).build());
        entityManager.persistAndFlush(NotificationTask.builder()
                .orderId(o2.getId()).consumerEmail("bob@test.com").content("c")
                .status(NotificationStatus.FAILED).attempts(2)
                .createdAt(Instant.now()).build());

        Page<Order> completed = orderRepository.findAll(
                OrderSpecifications.hasNotificationStatus(NotificationStatus.COMPLETED),
                PageRequest.of(0, 20));

        Page<Order> failed = orderRepository.findAll(
                OrderSpecifications.hasNotificationStatus(NotificationStatus.FAILED),
                PageRequest.of(0, 20));

        assertThat(completed.getContent()).hasSize(1);
        assertThat(completed.getContent().get(0).getCustomerName()).isEqualTo("Alice");
        assertThat(failed.getContent()).hasSize(1);
        assertThat(failed.getContent().get(0).getCustomerName()).isEqualTo("Bob");
    }

    @Test
    @DisplayName("hasNotificationStatus with null returns all orders")
    void hasNotificationStatus_null() {
        persistOrder("Alice", "alice@test.com");
        persistOrder("Bob", "bob@test.com");

        Page<Order> result = orderRepository.findAll(
                OrderSpecifications.hasNotificationStatus(null), PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(2);
    }

    @Test
    @DisplayName("hasNotificationStatus returns empty when no matching tasks")
    void hasNotificationStatus_noMatch() {
        persistOrder("Alice", "alice@test.com");

        Page<Order> result = orderRepository.findAll(
                OrderSpecifications.hasNotificationStatus(NotificationStatus.PROCESSING),
                PageRequest.of(0, 20));

        assertThat(result.getContent()).isEmpty();
    }
}