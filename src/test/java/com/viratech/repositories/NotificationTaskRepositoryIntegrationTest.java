package com.viratech.repositories;

import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class NotificationTaskRepositoryIntegrationTest {

    @Autowired private NotificationTaskRepository repository;

    @Test
    @DisplayName("Should save and retrieve a NotificationTask")
    void saveAndRetrieve() {
        NotificationTask task = NotificationTask.builder()
                .orderId(1L).consumerEmail("a@test.com").content("Order: 1")
                .status(NotificationStatus.PENDING).attempts(0)
                .createdAt(Instant.now()).build();

        NotificationTask saved = repository.saveAndFlush(task);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(saved.getAttempts()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should update status and error fields")
    void updateStatus() {
        NotificationTask task = NotificationTask.builder()
                .orderId(1L).consumerEmail("a@test.com").content("Order: 1")
                .status(NotificationStatus.PENDING).attempts(0)
                .createdAt(Instant.now()).build();
        NotificationTask saved = repository.saveAndFlush(task);

        saved.setStatus(NotificationStatus.FAILED);
        saved.setLastError("TIMEOUT");
        saved.setAttempts(1);
        repository.saveAndFlush(saved);

        Optional<NotificationTask> found = repository.findById(saved.getId());
        assertThat(found).isPresent();
        assertThat(found.get().getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(found.get().getLastError()).isEqualTo("TIMEOUT");
        assertThat(found.get().getAttempts()).isEqualTo(1);
    }

    @Test
    @DisplayName("findByOrderIdIn should return matching tasks")
    void findByOrderIdIn_matching() {
        NotificationTask t1 = NotificationTask.builder()
                .orderId(10L).consumerEmail("a@test.com").content("c1")
                .status(NotificationStatus.PENDING).attempts(0)
                .createdAt(Instant.now()).build();
        NotificationTask t2 = NotificationTask.builder()
                .orderId(20L).consumerEmail("b@test.com").content("c2")
                .status(NotificationStatus.COMPLETED).attempts(1)
                .createdAt(Instant.now()).build();
        NotificationTask t3 = NotificationTask.builder()
                .orderId(30L).consumerEmail("c@test.com").content("c3")
                .status(NotificationStatus.PENDING).attempts(0)
                .createdAt(Instant.now()).build();
        repository.saveAllAndFlush(List.of(t1, t2, t3));

        List<NotificationTask> result = repository.findByOrderIdIn(List.of(10L, 30L));

        assertThat(result).hasSize(2);
        assertThat(result).extracting(NotificationTask::getOrderId)
                .containsExactlyInAnyOrder(10L, 30L);
    }

    @Test
    @DisplayName("findByOrderIdIn should return empty for non-existent orderIds")
    void findByOrderIdIn_empty() {
        NotificationTask task = NotificationTask.builder()
                .orderId(1L).consumerEmail("a@test.com").content("c")
                .status(NotificationStatus.PENDING).attempts(0)
                .createdAt(Instant.now()).build();
        repository.saveAndFlush(task);

        List<NotificationTask> result = repository.findByOrderIdIn(List.of(999L));
        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("Should persist and read all enum statuses correctly")
    void enumStatusPersistence() {
        for (NotificationStatus status : NotificationStatus.values()) {
            NotificationTask task = NotificationTask.builder()
                    .orderId(1L).consumerEmail("a@test.com").content("c")
                    .status(status).attempts(0)
                    .createdAt(Instant.now()).build();
            NotificationTask saved = repository.saveAndFlush(task);
            assertThat(repository.findById(saved.getId()).orElseThrow().getStatus())
                    .isEqualTo(status);
        }
    }
}