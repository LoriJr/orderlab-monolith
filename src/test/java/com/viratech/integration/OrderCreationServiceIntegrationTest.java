package com.viratech.integration;

import com.viratech.clients.NotificationClient;
import com.viratech.dtos.CreateOrderRequest;
import com.viratech.dtos.OrderCreationResult;
import com.viratech.dtos.OrderItemRequest;
import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import com.viratech.models.Order;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.repositories.OrderRepository;
import com.viratech.services.OrderCreationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class OrderCreationServiceIntegrationTest {

    @Autowired private OrderCreationService service;
    @Autowired private OrderRepository orderRepository;
    @Autowired private NotificationTaskRepository taskRepository;

    @MockitoBean private NotificationClient notificationClient;

    @Test
    @Transactional
    @DisplayName("createOrder persists Order with correct total and creates NotificationTask")
    void createOrder_persistsEverything() {
        var request = new CreateOrderRequest("Alice", "alice@test.com",
                List.of(new OrderItemRequest("Widget", 3, new BigDecimal("15.00")),
                        new OrderItemRequest("Gadget", 1, new BigDecimal("50.00"))));

        OrderCreationResult result = service.createOrder(request);

        assertThat(result.order().customerName()).isEqualTo("Alice");
        assertThat(result.order().customerEmail()).isEqualTo("alice@test.com");
        assertThat(result.order().totalAmount()).isEqualByComparingTo("95.00");
        assertThat(result.order().items()).hasSize(2);
        assertThat(result.notificationTaskId()).isNotNull();

        Order persistedOrder = orderRepository.findById(result.order().id()).orElseThrow();
        assertThat(persistedOrder.getItems()).hasSize(2);
        assertThat(persistedOrder.getTotalAmount()).isEqualByComparingTo("95.00");

        NotificationTask task = taskRepository.findById(result.notificationTaskId()).orElseThrow();
        assertThat(task.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(task.getOrderId()).isEqualTo(persistedOrder.getId());
        assertThat(task.getConsumerEmail()).isEqualTo("alice@test.com");
        assertThat(task.getContent()).isEqualTo("Order: " + persistedOrder.getId());
    }

    @Test
    @Transactional
    @DisplayName("createOrder rejects orders that exceed maximum amount")
    void createOrder_rejectsExcessiveAmount() {
        var request = new CreateOrderRequest("Big Buyer", "big@test.com",
                List.of(new OrderItemRequest("Mega", 1, new BigDecimal("99999999999999999.99")),
                        new OrderItemRequest("Extra", 1, new BigDecimal("1.00"))));

        assertThatThrownBy(() -> service.createOrder(request))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Order total exceeds the supported limit");
    }

    @Test
    @Transactional
    @DisplayName("createOrder handles single-item order")
    void createOrder_singleItem() {
        var request = new CreateOrderRequest("Solo Buyer", "solo@test.com",
                List.of(new OrderItemRequest("One Item", 5, new BigDecimal("10.00"))));

        OrderCreationResult result = service.createOrder(request);

        assertThat(result.order().totalAmount()).isEqualByComparingTo("50.00");
        assertThat(result.order().items()).hasSize(1);

        Order order = orderRepository.findById(result.order().id()).orElseThrow();
        assertThat(order.getItems().get(0).getDescription()).isEqualTo("One Item");
        assertThat(order.getItems().get(0).getQuantity()).isEqualTo(5);
    }

    @Test
    @Transactional
    @DisplayName("createdAt is auto-populated on persist")
    void createdAtAutoPopulated() {
        var request = new CreateOrderRequest("TimeTest", "time@test.com",
                List.of(new OrderItemRequest("A", 1, BigDecimal.ONE)));

        OrderCreationResult result = service.createOrder(request);

        Order order = orderRepository.findById(result.order().id()).orElseThrow();
        assertThat(order.getCreatedAt()).isNotNull();
    }
}