package com.viratech.controllers;

import com.viratech.exceptions.ResourceNotFoundException;
import tools.jackson.databind.ObjectMapper;
import com.viratech.dtos.*;
import com.viratech.enums.NotificationStatus;
import com.viratech.services.NotificationTaskService;
import com.viratech.services.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(OrderController.class)
class OrderControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private OrderService orderService;
    @MockitoBean private NotificationTaskService notificationTaskService;

    @Test
    @DisplayName("POST /api/v1/orders returns 201 with order response")
    void createOrder_returns201() throws Exception {
        var request = new CreateOrderRequest("John", "john@test.com",
                List.of(new OrderItemRequest("Item", 1, new BigDecimal("10.00"))));
        var response = new OrderResponse(1L, "John", "john@test.com",
                new BigDecimal("10.00"), Instant.now(),
                List.of(new OrderItemResponse(1L, "Item", 1, new BigDecimal("10.00"))));

        when(orderService.createOrder(any(CreateOrderRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.customerName").value("John"))
                .andExpect(jsonPath("$.customerEmail").value("john@test.com"));
    }

    @Test
    @DisplayName("POST /api/v1/orders returns 400 for invalid body")
    void createOrder_invalidBody_returns400() throws Exception {
        var invalidRequest = new CreateOrderRequest("", "", List.of());

        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id} returns 200 with order")
    void findById_returns200() throws Exception {
        var response = new OrderResponse(1L, "Alice", "alice@test.com",
                BigDecimal.TEN, Instant.now(), List.of());

        when(orderService.findOrderById(1L)).thenReturn(response);

        mockMvc.perform(get("/api/v1/orders/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.customerName").value("Alice"));
    }

    @Test
    @DisplayName("GET /api/v1/orders returns paginated results")
    void findOrders_returnsPaginated() throws Exception {
        var resp = new OrderResponse(1L, "Bob", "bob@test.com",
                BigDecimal.ONE, Instant.now(), List.of());
        var page = new org.springframework.data.domain.PageImpl<>(List.of(resp));

        when(orderService.findOrders(any(), any())).thenReturn(page);

        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.numberOfElements").value(1));
    }

    @Test
    @DisplayName("GET /api/v1/orders with customerName filter")
    void findOrders_withFilter() throws Exception {
        var resp = new OrderResponse(1L, "Alice", "alice@test.com",
                BigDecimal.ONE, Instant.now(), List.of());
        var page = new org.springframework.data.domain.PageImpl<>(List.of(resp));

        when(orderService.findOrders(eq("Alice"), any())).thenReturn(page);

        mockMvc.perform(get("/api/v1/orders").param("customerName", "Alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].customerName").value("Alice"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/notification-status returns orders with notification")
    void findOrdersByNotificationStatus_returns200() throws Exception {
        var notification = new NotificationSummaryResponse(5L, NotificationStatus.COMPLETED,
                1, Instant.now(), Instant.now(), null);
        var summary = new OrderSummaryResponse(1L, "Alice", "a@b.com",
                BigDecimal.TEN, Instant.now(), notification);
        var page = new org.springframework.data.domain.PageImpl<>(List.of(summary));

        when(orderService.findOrdersWithNotificationStatus(eq(NotificationStatus.COMPLETED), any()))
                .thenReturn(page);

        mockMvc.perform(get("/api/v1/orders/notification-status")
                        .param("notificationStatus", "COMPLETED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].notification.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id}/notification returns notification task")
    void findNotification_returns200() throws Exception {
        var notification = new NotificationTaskResponse(1L, 1L, NotificationStatus.COMPLETED,
                1, Instant.now(), Instant.now(), Instant.now());

        when(notificationTaskService.findByOrderId(1L)).thenReturn(notification);

        mockMvc.perform(get("/api/v1/orders/1/notification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.orderId").value(1))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id}/notification returns 404 when order has no notification")
    void findNotification_returns404WhenNotFound() throws Exception {
        Long orderId = 99L;
        String message = "Notification not found by orderId: " + orderId;

        when(notificationTaskService.findByOrderId(orderId))
                .thenThrow(new ResourceNotFoundException(message));

        mockMvc.perform(get("/api/v1/orders/{id}/notification", orderId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.errors").doesNotExist());
    }
}