package com.viratech.services;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationRetryPolicyTest {

    @Test
    @DisplayName("default protocol values cover a 60 s outage: waits of 5, 10, 20 and 40 s")
    void defaultBackoffSequence() {
        var policy = new NotificationRetryPolicy(5, 5000, 2.0, 60000);

        assertThat(policy.backoffAfter(1)).isEqualTo(Duration.ofSeconds(5));
        assertThat(policy.backoffAfter(2)).isEqualTo(Duration.ofSeconds(10));
        assertThat(policy.backoffAfter(3)).isEqualTo(Duration.ofSeconds(20));
        assertThat(policy.backoffAfter(4)).isEqualTo(Duration.ofSeconds(40));
        assertThat(policy.shouldRetry(4)).isTrue();
        assertThat(policy.shouldRetry(5)).isFalse();
    }

    @Test
    @DisplayName("backoff is capped at the maximum")
    void backoffIsCapped() {
        var policy = new NotificationRetryPolicy(10, 5000, 2.0, 60000);

        assertThat(policy.backoffAfter(8)).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    @DisplayName("invalid values are rejected at startup")
    void invalidValues() {
        assertThatThrownBy(() -> new NotificationRetryPolicy(0, 5000, 2.0, 60000))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotificationRetryPolicy(3, 5000, 0.5, 60000))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
