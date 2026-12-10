package com.viratech.dtos;

import com.viratech.enums.NotificationStatus;

import java.time.Instant;

public record NotificationSummaryResponse(
        Long id,
        NotificationStatus status,
        Integer attempts,
        Instant startedAt,
        Instant completedAt,
        String lastError
) {}
