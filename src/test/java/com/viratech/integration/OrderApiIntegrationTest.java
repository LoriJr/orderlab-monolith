package com.viratech.integration;

import com.viratech.clients.NotificationClient;
import com.viratech.dtos.CreateOrderRequest;
import com.viratech.dtos.OrderItemRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class OrderApiIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private NotificationClient notificationClient;

    private String createOrderBody(String name, String email, int qty, String price) throws Exception {
        var request = new CreateOrderRequest(name, email,
                List.of(new OrderItemRequest("Item A", qty, new BigDecimal(price))));
        return objectMapper.writeValueAsString(request);
    }

    @Test
    @DisplayName("POST creates order, returns 201, then GET /{id} reads persisted data")
    void createThenRead() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createOrderBody("Alice", "alice@test.com", 2, "25.00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerName").value("Alice"))
                .andExpect(jsonPath("$.customerEmail").value("alice@test.com"))
                .andExpect(jsonPath("$.totalAmount").value(50.00))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].description").value("Item A"))
                .andReturn();

        ObjectNode json = (ObjectNode) objectMapper.readTree(created.getResponse().getContentAsString());
        long id = json.get("id").asLong();

        mockMvc.perform(get("/api/v1/orders/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.customerName").value("Alice"))
                .andExpect(jsonPath("$.totalAmount").value(50.00));
    }

    @Test
    @DisplayName("POST with invalid body returns 400")
    void createInvalid_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateOrderRequest("", "", List.of()))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET list with customerName filter returns persisted order")
    void findOrders_withFilter() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createOrderBody("Filtered Buyer", "filter@test.com", 1, "10.00")))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/orders").param("customerName", "Filtered"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].customerName").value("Filtered Buyer"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("POST then notification-status shows COMPLETED after mocked send")
    void notificationStatus_afterCreate() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createOrderBody("Notify Me", "notify@test.com", 1, "15.00")))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/orders/notification-status")
                        .param("notificationStatus", "COMPLETED")
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[*].customerName").value(
                        org.hamcrest.Matchers.hasItem("Notify Me")));
    }
}