package com.viratech.integration;

import com.viratech.clients.NotificationClient;
import com.viratech.dtos.NotificationRequest;
import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.services.NotificationTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class NotificationTaskServiceIntegrationTest {

    @Autowired private NotificationTaskService service;
    @Autowired private NotificationTaskRepository repository;

    @MockitoBean private NotificationClient notificationClient;

    private Long taskId;

    @BeforeEach
    void setUp() {
        NotificationTask task = NotificationTask.builder()
                .orderId(1L).consumerEmail("test@test.com").content("Order: 1")
                .status(NotificationStatus.PENDING).attempts(0)
                .createdAt(Instant.now()).build();
        taskId = repository.saveAndFlush(task).getId();
    }

    @Test
    @Transactional
    @DisplayName("start sets status to PROCESSING and increments attempts")
    void start_pendingToProcessing() {
        NotificationRequest request = service.start(taskId);

        assertThat(request.consumerEmail()).isEqualTo("test@test.com");
        assertThat(request.content()).isEqualTo("Order: 1");

        NotificationTask updated = repository.findById(taskId).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(NotificationStatus.PROCESSING);
        assertThat(updated.getAttempts()).isEqualTo(1);
        assertThat(updated.getStartedAt()).isNotNull();
        assertThat(updated.getLastError()).isNull();
    }

    @Test
    @Transactional
    @DisplayName("start throws when task is not PENDING")
    void start_notPending_throws() {
        service.start(taskId);

        assertThatThrownBy(() -> service.start(taskId))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Task is not pending");
    }

    @Test
    @Transactional
    @DisplayName("start throws when task does not exist")
    void start_notFound_throws() {
        assertThatThrownBy(() -> service.start(9999L))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Task not found: 9999");
    }

    @Test
    @Transactional
    @DisplayName("full lifecycle: pending -> processing -> completed")
    void fullLifecycle_complete() {
        service.start(taskId);
        service.complete(taskId);

        NotificationTask task = repository.findById(taskId).orElseThrow();
        assertThat(task.getStatus()).isEqualTo(NotificationStatus.COMPLETED);
        assertThat(task.getCompletedAt()).isNotNull();
        assertThat(task.getAttempts()).isEqualTo(1);
        assertThat(task.getLastError()).isNull();
    }

    @Test
    @Transactional
    @DisplayName("full lifecycle: pending -> processing -> failed")
    void fullLifecycle_fail() {
        service.start(taskId);
        service.fail(taskId, "SIMULATOR_HTTP_500");

        NotificationTask task = repository.findById(taskId).orElseThrow();
        assertThat(task.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(task.getLastError()).isEqualTo("SIMULATOR_HTTP_500");
        assertThat(task.getAttempts()).isEqualTo(1);
    }

    @Test
    @Transactional
    @DisplayName("fail throws when task does not exist")
    void fail_notFound_throws() {
        assertThatThrownBy(() -> service.fail(9999L, "err"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Task not found: 9999");
    }
}