package com.viratech.dtos;

import java.math.BigDecimal;
import java.time.Instant;

public record OrderSummaryResponse(
        Long id,
        String customerName,
        String customerEmail,
        BigDecimal totalAmount,
        Instant createdAt,
        NotificationSummaryResponse notification
) {}
