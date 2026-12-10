package com.viratech.mappers;

import com.viratech.dtos.NotificationTaskResponse;
import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationMapperTest {

    private NotificationMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new NotificationMapper();
    }

    @Test
    @DisplayName("notificationResponseDto maps all fields correctly")
    void notificationResponseDto_mapsAllFields() {
        Instant created = Instant.parse("2024-01-01T00:00:00Z");
        Instant started = Instant.parse("2024-01-01T00:01:00Z");
        Instant completed = Instant.parse("2024-01-01T00:02:00Z");

        NotificationTask task = NotificationTask.builder()
                .id(1L).orderId(42L).status(NotificationStatus.COMPLETED)
                .attempts(2).createdAt(created).startedAt(started)
                .completedAt(completed).consumerEmail("a@b.com").content("test")
                .build();

        NotificationTaskResponse response = mapper.notificationResponseDto(task);

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.orderId()).isEqualTo(42L);
        assertThat(response.status()).isEqualTo(NotificationStatus.COMPLETED);
        assertThat(response.attempts()).isEqualTo(2);
        assertThat(response.createdAt()).isEqualTo(created);
        assertThat(response.startedAt()).isEqualTo(started);
        assertThat(response.completedAt()).isEqualTo(completed);
    }

    @Test
    @DisplayName("notificationResponseDto handles null optional fields")
    void notificationResponseDto_nullOptionalFields() {
        Instant created = Instant.now();
        NotificationTask task = NotificationTask.builder()
                .id(5L).orderId(10L).status(NotificationStatus.PENDING)
                .attempts(0).createdAt(created)
                .consumerEmail("x@y.com").content("c").build();

        NotificationTaskResponse response = mapper.notificationResponseDto(task);

        assertThat(response.id()).isEqualTo(5L);
        assertThat(response.status()).isEqualTo(NotificationStatus.PENDING);
        assertThat(response.startedAt()).isNull();
        assertThat(response.completedAt()).isNull();
    }
}
