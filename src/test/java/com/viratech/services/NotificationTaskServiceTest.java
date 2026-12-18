package com.viratech.services;

import com.viratech.dtos.NotificationRequest;
import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import com.viratech.repositories.NotificationTaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationTaskServiceTest {

    @Mock private NotificationTaskRepository repository;

    /** Politica real (nao mock) usada pelos testes de nova tentativa das variantes B e C. */
    @Spy private NotificationRetryPolicy retryPolicy = new NotificationRetryPolicy(3, 1000, 2.0, 10000);

    @InjectMocks private NotificationTaskService taskService;

    private NotificationTask task;

    @BeforeEach
    void setUp() {
        task = NotificationTask.builder()
                .id(1L).orderId(10L).consumerEmail("a@b.com")
                .content("Order: 10").status(NotificationStatus.PENDING)
                .attempts(0).createdAt(Instant.now()).build();
    }

    @Test
    @DisplayName("start sets status to PROCESSING and increments attempts")
    void start_pendingTask() {
        when(repository.findById(1L)).thenReturn(Optional.of(task));

        NotificationRequest result = taskService.start(1L);

        assertThat(result.consumerEmail()).isEqualTo("a@b.com");
        assertThat(result.content()).isEqualTo("Order: 10");
        assertThat(task.getStatus()).isEqualTo(NotificationStatus.PROCESSING);
        assertThat(task.getAttempts()).isEqualTo(1);
        assertThat(task.getStartedAt()).isNotNull();
        assertThat(task.getLastError()).isNull();
    }

    @Test
    @DisplayName("start throws when task is not PENDING")
    void start_notPending_throws() {
        task.setStatus(NotificationStatus.COMPLETED);
        when(repository.findById(1L)).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> taskService.start(1L))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Task is not pending");
    }

    @Test
    @DisplayName("start throws when task not found")
    void start_notFound_throws() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.start(99L))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Task not found: 99");
    }

    @Test
    @DisplayName("complete sets status to COMPLETED with timestamp")
    void complete_success() {
        task.setStatus(NotificationStatus.PROCESSING);
        task.setAttempts(1);
        when(repository.findById(1L)).thenReturn(Optional.of(task));

        taskService.complete(1L);

        assertThat(task.getStatus()).isEqualTo(NotificationStatus.COMPLETED);
        assertThat(task.getCompletedAt()).isNotNull();
        assertThat(task.getLastError()).isNull();
    }

    @Test
    @DisplayName("fail sets status to FAILED with error message")
    void fail_setsStatusAndError() {
        task.setStatus(NotificationStatus.PROCESSING);
        when(repository.findById(1L)).thenReturn(Optional.of(task));

        taskService.fail(1L, "HTTP_500");

        assertThat(task.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(task.getLastError()).isEqualTo("HTTP_500");
    }

    @Test
    @DisplayName("fail throws when task not found")
    void fail_notFound_throws() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.fail(99L, "err"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Task not found: 99");
    }

    @Test
    @DisplayName("complete throws when task not found")
    void complete_notFound_throws() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.complete(99L))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Task not found: 99");
    }

    @Test
    void failNotFound_TaskByOrderId(){
        Long orderId = 99L;

        when(repository.findByOrderId(orderId)).thenReturn(Optional.empty());
        RuntimeException ex = assertThrows(RuntimeException.class,
                ()-> taskService.findByOrderId(orderId));

        assertThat(ex).isNotNull();
        assertEquals("Notification not found by orderId: " + orderId, ex.getMessage());
    }

    // -------------------------------------------------------------------------
    // Variantes B e C: tarefas reservadas pelo worker (loadRequest) e nova
    // tentativa (failOrRetry). Usam a NotificationRetryPolicy real do @Spy:
    // 3 tentativas, esperas de 1 s e 2 s.
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("loadRequest returns the payload without changing the claimed task")
    void loadRequest_keepsClaimedTask() {
        task.setStatus(NotificationStatus.PROCESSING);
        task.setAttempts(1);
        when(repository.findById(1L)).thenReturn(Optional.of(task));

        NotificationRequest request = taskService.loadRequest(1L);

        assertThat(request).isEqualTo(new NotificationRequest("a@b.com", "Order: 10"));
        assertThat(task.getStatus()).isEqualTo(NotificationStatus.PROCESSING);
        assertThat(task.getAttempts()).isEqualTo(1);
    }

    @Test
    @DisplayName("failOrRetry returns the task to PENDING with the next attempt scheduled")
    void failOrRetry_schedulesRetry() {
        task.setStatus(NotificationStatus.PROCESSING);
        task.setAttempts(1);
        when(repository.findById(1L)).thenReturn(Optional.of(task));
        Instant before = Instant.now();

        boolean retry = taskService.failOrRetry(1L, "SIMULATOR_HTTP_503");

        assertThat(retry).isTrue();
        assertThat(task.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(task.getLastError()).isEqualTo("SIMULATOR_HTTP_503");
        assertThat(task.getNextAttemptAt())
                .isBetween(before.plus(Duration.ofMillis(900)), Instant.now().plus(Duration.ofMillis(1100)));
    }

    @Test
    @DisplayName("failOrRetry ends in FAILED when attempts are exhausted")
    void failOrRetry_exhausted() {
        task.setStatus(NotificationStatus.PROCESSING);
        task.setAttempts(3);
        when(repository.findById(1L)).thenReturn(Optional.of(task));

        boolean retry = taskService.failOrRetry(1L, "SIMULATOR_COMMUNICATION_ERROR");

        assertThat(retry).isFalse();
        assertThat(task.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(task.getLastError()).isEqualTo("SIMULATOR_COMMUNICATION_ERROR");
    }
}
