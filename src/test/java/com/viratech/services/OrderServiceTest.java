package com.viratech.services;

import com.viratech.dispatch.NotificationDispatcher;
import com.viratech.dtos.*;
import com.viratech.enums.NotificationStatus;
import com.viratech.mappers.OrderMapper;
import com.viratech.models.NotificationTask;
import com.viratech.models.Order;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.repositories.OrderRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock private OrderCreationService orderCreationService;
    @Mock private NotificationDispatcher notificationDispatcher;
    @Mock private OrderRepository orderRepository;
    @Mock private NotificationTaskRepository notificationTaskRepository;
    @Mock private OrderMapper mapper;

    @InjectMocks private OrderService orderService;

    @Test
    @DisplayName("createOrder delegates to creationService and notificationDispatcher")
    void createOrder_delegatesCorrectly() {
        var request = new CreateOrderRequest("A", "a@b.com",
                List.of(new OrderItemRequest("I", 1, BigDecimal.ONE)));
        var orderResp = new OrderResponse(1L, "A", "a@b.com",
                BigDecimal.ONE, Instant.now(), List.of());
        var result = new OrderCreationResult(orderResp, 99L);

        when(orderCreationService.createOrder(request)).thenReturn(result);

        OrderResponse response = orderService.createOrder(request);

        assertThat(response).isEqualTo(orderResp);
        verify(orderCreationService).createOrder(request);
        verify(notificationDispatcher).dispatch(99L);
    }

    @Test
    @DisplayName("findOrderById returns mapped order when found")
    void findOrderById_whenFound() {
        Long id = 1L;
        Order order = Order.builder().id(id).customerName("A")
                .customerEmail("a@b.com").totalAmount(BigDecimal.TEN)
                .createdAt(Instant.now()).items(List.of()).build();
        var resp = new OrderResponse(id, "A", "a@b.com",
                BigDecimal.TEN, Instant.now(), List.of());

        when(orderRepository.findById(id)).thenReturn(Optional.of(order));
        when(mapper.createOrderResponseDto(order)).thenReturn(resp);

        OrderResponse result = orderService.findOrderById(id);

        assertThat(result).isEqualTo(resp);
        verify(orderRepository).findById(id);
    }

    @Test
    @DisplayName("findOrderById throws RuntimeException when not found")
    void findOrderById_whenNotFound() {
        when(orderRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.findOrderById(999L))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Resource not found");
    }

    @Test
    @DisplayName("findOrders returns mapped page")
    void findOrders_returnsMappedPage() {
        Order order = Order.builder().id(1L).customerName("Alice")
                .customerEmail("a@b.com").totalAmount(BigDecimal.TEN)
                .createdAt(Instant.now()).items(List.of()).build();
        Page<Order> page = new PageImpl<>(List.of(order));
        var resp = new OrderResponse(1L, "Alice", "a@b.com",
                BigDecimal.TEN, Instant.now(), List.of());

        when(orderRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(page);
        when(mapper.createOrderResponseDto(order)).thenReturn(resp);

        Page<OrderResponse> result = orderService.findOrders("Alice", PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0)).isEqualTo(resp);
    }

    @Test
    @DisplayName("findOrdersWithNotificationStatus returns orders with notification info")
    void findOrdersWithNotificationStatus_withTask() {
        Order order = Order.builder().id(1L).customerName("Alice")
                .customerEmail("a@b.com").totalAmount(BigDecimal.TEN)
                .createdAt(Instant.now()).items(List.of()).build();
        Page<Order> page = new PageImpl<>(List.of(order));

        NotificationTask task = NotificationTask.builder().id(5L).orderId(1L)
                .status(NotificationStatus.COMPLETED).attempts(1)
                .startedAt(Instant.now()).completedAt(Instant.now())
                .consumerEmail("a@b.com").content("test").build();

        when(orderRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);
        when(notificationTaskRepository.findByOrderIdIn(List.of(1L))).thenReturn(List.of(task));

        Page<OrderSummaryResponse> result = orderService.findOrdersWithNotificationStatus(
                NotificationStatus.COMPLETED, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        OrderSummaryResponse summary = result.getContent().get(0);
        assertThat(summary.id()).isEqualTo(1L);
        assertThat(summary.notification()).isNotNull();
        assertThat(summary.notification().status()).isEqualTo(NotificationStatus.COMPLETED);
    }

    @Test
    @DisplayName("findOrdersWithNotificationStatus returns null notification when no task")
    void findOrdersWithNotificationStatus_withoutTask() {
        Order order = Order.builder().id(1L).customerName("Alice")
                .customerEmail("a@b.com").totalAmount(BigDecimal.TEN)
                .createdAt(Instant.now()).items(List.of()).build();
        Page<Order> page = new PageImpl<>(List.of(order));

        when(orderRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);
        when(notificationTaskRepository.findByOrderIdIn(List.of(1L))).thenReturn(List.of());

        Page<OrderSummaryResponse> result = orderService.findOrdersWithNotificationStatus(
                NotificationStatus.PENDING, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).notification()).isNull();
    }

    @Test
    @DisplayName("findOrdersWithNotificationStatus returns empty page when no orders")
    void findOrdersWithNotificationStatus_emptyPage() {
        Page<Order> emptyPage = new PageImpl<>(List.of());
        when(orderRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage);

        Page<OrderSummaryResponse> result = orderService.findOrdersWithNotificationStatus(
                NotificationStatus.FAILED, PageRequest.of(0, 20));

        assertThat(result.getContent()).isEmpty();
        verify(notificationTaskRepository, never()).findByOrderIdIn(any());
    }
}

