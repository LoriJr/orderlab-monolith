package com.viratech.repositories;

import com.viratech.models.Order;
import com.viratech.models.OrderItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class OrderRepositoryIntegrationTest {

    @Autowired private OrderRepository repository;
    @Autowired private TestEntityManager entityManager;

    @Test
    @DisplayName("Should save and retrieve an Order")
    void saveAndRetrieve() {
        Order order = Order.builder()
                .customerName("Alice").customerEmail("alice@test.com")
                .totalAmount(new BigDecimal("50.00")).createdAt(Instant.now())
                .items(new ArrayList<>()).build();

        Order saved = repository.saveAndFlush(order);

        assertThat(saved.getId()).isNotNull();

        Optional<Order> found = repository.findById(saved.getId());
        assertThat(found).isPresent();
        assertThat(found.get().getCustomerName()).isEqualTo("Alice");
        assertThat(found.get().getCustomerEmail()).isEqualTo("alice@test.com");
        assertThat(found.get().getTotalAmount()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Should cascade persist OrderItems with Order")
    void cascadePersistOrderItems() {
        Order order = Order.builder()
                .customerName("Bob").customerEmail("bob@test.com")
                .totalAmount(new BigDecimal("30.00")).createdAt(Instant.now())
                .items(new ArrayList<>()).build();
        order.addItem(OrderItem.builder().description("Widget").quantity(2)
                .unitPrice(new BigDecimal("15.00")).build());
        order.addItem(OrderItem.builder().description("Gadget").quantity(1)
                .unitPrice(new BigDecimal("5.00")).build());

        Order saved = repository.saveAndFlush(order);
        entityManager.clear();

        Optional<Order> found = repository.findById(saved.getId());
        assertThat(found).isPresent();
        assertThat(found.get().getItems()).hasSize(2);
        assertThat(found.get().getItems().get(0).getDescription()).isEqualTo("Widget");
    }

    @Test
    @DisplayName("Should update an existing Order")
    void updateOrder() {
        Order order = Order.builder()
                .customerName("Charlie").customerEmail("charlie@test.com")
                .totalAmount(new BigDecimal("10.00")).createdAt(Instant.now())
                .items(new ArrayList<>()).build();
        Order saved = repository.saveAndFlush(order);

        saved.setCustomerName("Charlie Updated");
        saved.setTotalAmount(new BigDecimal("25.00"));
        repository.saveAndFlush(saved);
        entityManager.clear();

        Order found = repository.findById(saved.getId()).orElseThrow();
        assertThat(found.getCustomerName()).isEqualTo("Charlie Updated");
        assertThat(found.getTotalAmount()).isEqualByComparingTo("25.00");
    }

    @Test
    @DisplayName("Should delete an Order")
    void deleteOrder() {
        Order order = Order.builder()
                .customerName("Dave").customerEmail("dave@test.com")
                .totalAmount(BigDecimal.ONE).createdAt(Instant.now())
                .items(new ArrayList<>()).build();
        Order saved = repository.saveAndFlush(order);
        Long id = saved.getId();

        repository.deleteById(id);
        entityManager.flush();
        entityManager.clear();

        assertThat(repository.findById(id)).isEmpty();
    }

    @Test
    @DisplayName("Should findAll with pagination")
    void findAllWithPagination() {
        for (int i = 0; i < 5; i++) {
            Order order = Order.builder()
                    .customerName("Customer " + i).customerEmail("c" + i + "@test.com")
                    .totalAmount(new BigDecimal(i * 10)).createdAt(Instant.now())
                    .items(new ArrayList<>()).build();
            entityManager.persist(order);
        }
        entityManager.flush();

        Page<Order> page = repository.findAll(PageRequest.of(0, 3));
        assertThat(page.getContent()).hasSize(3);
        assertThat(page.getTotalElements()).isEqualTo(5);
        assertThat(page.getTotalPages()).isEqualTo(2);
    }

    @Test
    @DisplayName("Should findAll with Specification returning all when spec is conjunction")
    void findAllWithConjunction() {
        Order order = Order.builder()
                .customerName("Test").customerEmail("test@test.com")
                .totalAmount(BigDecimal.ONE).createdAt(Instant.now())
                .items(new ArrayList<>()).build();
        entityManager.persistAndFlush(order);

        Page<Order> page = repository.findAll(Specification.allOf(), PageRequest.of(0, 20));
        assertThat(page.getContent()).hasSize(1);
    }
}