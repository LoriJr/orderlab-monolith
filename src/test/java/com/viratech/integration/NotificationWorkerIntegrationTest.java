package com.viratech.integration;

import com.viratech.clients.NotificationClient;
import com.viratech.dtos.CreateOrderRequest;
import com.viratech.dtos.OrderItemRequest;
import com.viratech.dtos.OrderResponse;
import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.services.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Garantias de processamento da Variante B (projeto: "Testes de integracao
 * verificarao a equivalencia funcional e as garantias de processamento antes do
 * ensaio de desempenho"): resposta antes da notificacao, nova tentativa,
 * recuperacao de tarefa interrompida e ausencia de envio duplicado.
 */
@TestPropertySource(properties = {
        "orderlab.variant=B",
        "orderlab.retry.max-attempts=3",
        "orderlab.retry.initial-backoff-ms=50",
        "orderlab.retry.max-backoff-ms=50",
        "orderlab.worker.poll-interval-ms=20",
        "orderlab.worker.concurrency=4",
        "orderlab.worker.lease-timeout-ms=1000"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificationWorkerIntegrationTest extends PostgresTestbase {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    @Autowired private OrderService orderService;
    @Autowired private NotificationTaskRepository taskRepository;

    @MockitoBean private NotificationClient notificationClient;

    @Test
    @DisplayName("POST retorna antes de a notificacao terminar (base da H1)")
    void responseDoesNotWaitForNotification() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(inv -> {
            release.await(10, TimeUnit.SECONDS);
            return null;
        }).when(notificationClient).send(any(), any());

        long start = System.nanoTime();
        OrderResponse created = orderService.createOrder(order());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMs).isLessThan(1000);
        assertThat(taskRepository.findByOrderId(created.id()).orElseThrow().getStatus())
                .isIn(NotificationStatus.PENDING, NotificationStatus.PROCESSING);

        release.countDown();
        NotificationTask task = awaitStatus(created.id(), NotificationStatus.COMPLETED);
        assertThat(task.getCompletedAt()).isAfter(task.getCreatedAt());
    }

    @Test
    @DisplayName("falha na primeira tentativa e concluida na segunda")
    void retriesAfterFailure() {
        Set<Long> failedOnce = ConcurrentHashMap.newKeySet();
        doAnswer(inv -> {
            Long taskId = inv.getArgument(0);
            if (failedOnce.add(taskId)) {
                throw new ResourceAccessException("simulador fora do ar");
            }
            return null;
        }).when(notificationClient).send(any(), any());

        OrderResponse created = orderService.createOrder(order());
        NotificationTask task = awaitStatus(created.id(), NotificationStatus.COMPLETED);

        assertThat(task.getAttempts()).isEqualTo(2);
        assertThat(task.getLastError()).isNull();
        assertThat(task.getNextAttemptAt()).isNull();
    }

    @Test
    @DisplayName("tarefa deixada em PROCESSING por um processo que caiu e recuperada")
    void recoversTaskAfterLeaseExpires() {
        doNothing().when(notificationClient).send(any(), any());
        long orderId = 9_000_000L + ThreadLocalRandom.current().nextLong(1_000_000L);
        NotificationTask orphan = taskRepository.save(NotificationTask.builder()
                .orderId(orderId).consumerEmail("orphan@test.com").content("Order: " + orderId)
                .status(NotificationStatus.PROCESSING).attempts(1)
                .startedAt(Instant.now().minus(Duration.ofHours(1)))
                .build());

        NotificationTask task = awaitStatus(orderId, NotificationStatus.COMPLETED);

        assertThat(task.getAttempts()).isEqualTo(2);
        verify(notificationClient, times(1)).send(eq(orphan.getId()), any());
    }

    @Test
    @DisplayName("cada tarefa e enviada uma unica vez, mesmo com varias threads")
    void eachTaskSentOnce() {
        doNothing().when(notificationClient).send(any(), any());

        List<Long> orderIds = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            orderIds.add(orderService.createOrder(order()).id());
        }

        List<NotificationTask> tasks = orderIds.stream()
                .map(id -> awaitStatus(id, NotificationStatus.COMPLETED))
                .toList();

        for (NotificationTask task : tasks) {
            assertThat(task.getAttempts()).isEqualTo(1);
            verify(notificationClient, times(1)).send(eq(task.getId()), any());
        }
    }

    private NotificationTask awaitStatus(Long orderId, NotificationStatus expected) {
        return await()
                .atMost(TIMEOUT)
                .pollInterval(Duration.ofMillis(50))
                .until(() -> taskRepository.findByOrderId(orderId).orElse(null),
                        task -> task != null && task.getStatus() == expected);
    }

    private static CreateOrderRequest order() {
        return new CreateOrderRequest("Worker Buyer", "worker@test.com",
                List.of(new OrderItemRequest("Widget", 1, new BigDecimal("10.00"))));
    }
}
