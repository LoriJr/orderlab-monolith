package com.viratech.models;

import com.viratech.enums.NotificationStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "notification_tasks")
@Builder
@Setter
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class NotificationTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "consumer_email", nullable = false)
    private String consumerEmail;

    @Column(name = "content", nullable = false)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private NotificationStatus status = NotificationStatus.PENDING;

    @Builder.Default
    @Column(name = "attempts", nullable = false)
    private Integer attempts = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "last_error")
    private String lastError;

    /**
     * Variantes B e C: momento a partir do qual a tarefa PENDING pode ser tentada
     * de novo. Nulo significa elegivel imediatamente.
     */
    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = Instant.now();
        }
}
