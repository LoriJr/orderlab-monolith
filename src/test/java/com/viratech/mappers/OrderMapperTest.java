package com.viratech.mappers;

import com.viratech.dtos.CreateOrderRequest;
import com.viratech.dtos.OrderItemRequest;
import com.viratech.dtos.OrderResponse;
import com.viratech.models.Order;
import com.viratech.models.OrderItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OrderMapperTest {

    private OrderMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new OrderMapper();
    }

    @Test
    @DisplayName("createOrderResponseDto maps all fields correctly")
    void createOrderResponseDto_mapsAllFields() {
        Instant now = Instant.now();
        OrderItem item = OrderItem.builder().id(1L).description("Widget")
                .quantity(3).unitPrice(new BigDecimal("9.99")).build();

        Order order = Order.builder().id(10L).customerName("Alice")
                .customerEmail("alice@test.com").totalAmount(new BigDecimal("29.97"))
                .createdAt(now).items(List.of(item)).build();

        OrderResponse response = mapper.createOrderResponseDto(order);

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.customerName()).isEqualTo("Alice");
        assertThat(response.customerEmail()).isEqualTo("alice@test.com");
        assertThat(response.totalAmount()).isEqualByComparingTo("29.97");
        assertThat(response.createdAt()).isEqualTo(now);
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).id()).isEqualTo(1L);
        assertThat(response.items().get(0).description()).isEqualTo("Widget");
        assertThat(response.items().get(0).quantity()).isEqualTo(3);
        assertThat(response.items().get(0).unitPrice()).isEqualByComparingTo("9.99");
    }

    @Test
    @DisplayName("createOrderResponseDto maps empty items list")
    void createOrderResponseDto_emptyItems() {
        Order order = Order.builder().id(1L).customerName("Bob")
                .customerEmail("bob@test.com").totalAmount(BigDecimal.ZERO)
                .createdAt(Instant.now()).items(List.of()).build();

        OrderResponse response = mapper.createOrderResponseDto(order);

        assertThat(response.items()).isEmpty();
    }

    @Test
    @DisplayName("createOrderRequestEntity builds Order with items from request")
    void createOrderRequestEntity_buildsOrderWithItems() {
        var request = new CreateOrderRequest("John", "john@test.com",
                List.of(
                        new OrderItemRequest("A", 2, new BigDecimal("5.00")),
                        new OrderItemRequest("B", 1, new BigDecimal("12.50"))
                ));

        Order order = mapper.createOrderRequestEntity(request);

        assertThat(order.getCustomerName()).isEqualTo("John");
        assertThat(order.getCustomerEmail()).isEqualTo("john@test.com");
        assertThat(order.getItems()).hasSize(2);
        assertThat(order.getItems().get(0).getDescription()).isEqualTo("A");
        assertThat(order.getItems().get(0).getQuantity()).isEqualTo(2);
        assertThat(order.getItems().get(0).getUnitPrice()).isEqualByComparingTo("5.00");
        assertThat(order.getItems().get(1).getDescription()).isEqualTo("B");
        assertThat(order.getItems().get(1).getQuantity()).isEqualTo(1);
        assertThat(order.getItems().get(1).getUnitPrice()).isEqualByComparingTo("12.50");
    }

    @Test
    @DisplayName("createOrderRequestEntity links items to order via addItem")
    void createOrderRequestEntity_linksItemsToOrder() {
        var request = new CreateOrderRequest("X", "x@x.com",
                List.of(new OrderItemRequest("Item", 1, BigDecimal.ONE)));

        Order order = mapper.createOrderRequestEntity(request);

        assertThat(order.getItems().get(0).getOrder()).isSameAs(order);
    }
}
