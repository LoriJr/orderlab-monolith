package com.viratech.services;

import com.viratech.dtos.NotificationRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationPreparerTest {

    private final NotificationRequest request = new NotificationRequest("a@b.com", "Order: 1");

    @Test
    @DisplayName("CPU work does not change the notification payload")
    void cpuWorkKeepsPayload() {
        var preparer = new NotificationPreparer(10_000);

        preparer.prepare(request);

        assertThat(request).isEqualTo(new NotificationRequest("a@b.com", "Order: 1"));
        assertThat(preparer.iterations()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("zero iterations means no CPU work and negative is rejected")
    void zeroAndNegative() {
        new NotificationPreparer(0).prepare(request);
        assertThatThrownBy(() -> new NotificationPreparer(-1)).isInstanceOf(IllegalArgumentException.class);
    }
}
