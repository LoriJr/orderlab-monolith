package com.viratech.services;

import com.viratech.dtos.*;
import com.viratech.mappers.OrderMapper;
import com.viratech.models.NotificationTask;
import com.viratech.models.Order;
import com.viratech.models.OrderItem;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.repositories.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderCreationServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OrderMapper orderMapper;
    @Mock private NotificationTaskRepository notificationTaskRepository;

    @InjectMocks private OrderCreationService service;

    private CreateOrderRequest request;
    private Order orderWithItems;
    private Order savedOrder;
    private NotificationTask savedTask;

    @BeforeEach
    void setUp() {
        request = new CreateOrderRequest("John Doe", "john@example.com",
                List.of(new OrderItemRequest("Item A", 2, new BigDecimal("10.00")),
                        new OrderItemRequest("Item B", 1, new BigDecimal("5.50"))));

        orderWithItems = Order.builder()
                .customerName("John Doe").customerEmail("john@example.com")
                .totalAmount(BigDecimal.ZERO).createdAt(Instant.now())
                .items(new ArrayList<>()).build();
        orderWithItems.addItem(OrderItem.builder().id(1L)
                .description("Item A").quantity(2).unitPrice(new BigDecimal("10.00")).build());
        orderWithItems.addItem(OrderItem.builder().id(2L)
                .description("Item B").quantity(1).unitPrice(new BigDecimal("5.50")).build());

        savedOrder = Order.builder().id(42L).customerName("John Doe")
                .customerEmail("john@example.com").totalAmount(new BigDecimal("25.50"))
                .createdAt(Instant.now()).items(List.of()).build();

        savedTask = NotificationTask.builder().id(99L).orderId(42L)
                .consumerEmail("john@example.com").content("Order: 42").build();
    }

    @Test
    @DisplayName("Should create order with correct total")
    void shouldCreateOrderWithCorrectTotal() {
        var resp = new OrderResponse(42L, "John Doe", "john@example.com",
                new BigDecimal("25.50"), Instant.now(), List.of());
        when(orderMapper.createOrderRequestEntity(request)).thenReturn(orderWithItems);
        when(orderRepository.save(any())).thenReturn(savedOrder);
        when(notificationTaskRepository.save(any())).thenReturn(savedTask);
        when(orderMapper.createOrderResponseDto(savedOrder)).thenReturn(resp);

        OrderCreationResult result = service.createOrder(request);

        assertThat(result.order()).isEqualTo(resp);
        assertThat(result.notificationTaskId()).isEqualTo(99L);
        assertThat(orderWithItems.getTotalAmount()).isEqualByComparingTo("25.50");
    }

    @Test
    @DisplayName("Should throw when total exceeds max limit")
    void shouldThrowWhenTotalExceedsMax() {
        Order huge = Order.builder().customerName("B").customerEmail("b@b.com")
                .totalAmount(BigDecimal.ZERO).createdAt(Instant.now())
                .items(new ArrayList<>()).build();
        huge.addItem(OrderItem.builder().description("M").quantity(1)
                .unitPrice(new BigDecimal("99999999999999999.99")).build());
        huge.addItem(OrderItem.builder().description("E").quantity(1)
                .unitPrice(new BigDecimal("1.00")).build());

        var bigReq = new CreateOrderRequest("B", "b@b.com",
                List.of(new OrderItemRequest("M", 1, new BigDecimal("99999999999999999.99")),
                        new OrderItemRequest("E", 1, new BigDecimal("1.00"))));
        when(orderMapper.createOrderRequestEntity(bigReq)).thenReturn(huge);

        assertThatThrownBy(() -> service.createOrder(bigReq))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Order total exceeds the supported limit");
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should create notification task with correct fields")
    void shouldCreateNotificationTaskCorrectly() {
        var resp = new OrderResponse(42L, "John Doe", "john@example.com",
                new BigDecimal("25.50"), Instant.now(), List.of());
        when(orderMapper.createOrderRequestEntity(request)).thenReturn(orderWithItems);
        when(orderRepository.save(any())).thenReturn(savedOrder);
        when(notificationTaskRepository.save(any())).thenReturn(savedTask);
        when(orderMapper.createOrderResponseDto(savedOrder)).thenReturn(resp);

        service.createOrder(request);

        verify(notificationTaskRepository).save(argThat(t ->
                t.getOrderId().equals(42L)
                        && "john@example.com".equals(t.getConsumerEmail())
                        && "Order: 42".equals(t.getContent())));
    }

    @Test
    @DisplayName("Should handle single-item order")
    void shouldHandleSingleItemOrder() {
        var req = new CreateOrderRequest("Jane", "jane@ex.com",
                List.of(new OrderItemRequest("Solo", 3, new BigDecimal("7.00"))));
        Order order = Order.builder().customerName("Jane").customerEmail("jane@ex.com")
                .totalAmount(BigDecimal.ZERO).createdAt(Instant.now())
                .items(new ArrayList<>()).build();
        order.addItem(OrderItem.builder().description("Solo")
                .quantity(3).unitPrice(new BigDecimal("7.00")).build());

        Order saved = Order.builder().id(10L).customerName("Jane")
                .customerEmail("jane@ex.com").totalAmount(new BigDecimal("21.00"))
                .createdAt(Instant.now()).build();

        when(orderMapper.createOrderRequestEntity(req)).thenReturn(order);
        when(orderRepository.save(any())).thenReturn(saved);
        when(notificationTaskRepository.save(any())).thenReturn(
                NotificationTask.builder().id(20L).orderId(10L)
                        .consumerEmail("jane@ex.com").content("Order: 10").build());
        when(orderMapper.createOrderResponseDto(saved)).thenReturn(
                new OrderResponse(10L, "Jane", "jane@ex.com",
                        new BigDecimal("21.00"), Instant.now(), List.of()));

        var result = service.createOrder(req);
        assertThat(result.order().id()).isEqualTo(10L);
        assertThat(result.notificationTaskId()).isEqualTo(20L);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("21.00");
    }
}
