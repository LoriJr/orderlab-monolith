package com.viratech.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Regras de nova tentativa das variantes B e C (as mesmas nas duas, como exige o
 * projeto). A Variante A nao usa: faz uma unica tentativa.
 *
 * <p>Espera antes da tentativa n+1 = min(inicial x multiplicador^(n-1), maximo).
 * Com os padroes (5 tentativas; 5 s, x2, ate 60 s) as esperas sao 5, 10, 20 e 40 s,
 * 75 s no total: cobre a queda de 60 s do simulador usada no piloto, que gerou
 * cerca de 70 s de falhas. Os valores sao parametros do protocolo, registrados
 * antes da coleta.
 */
@Component
public class NotificationRetryPolicy {

    private final int maxAttempts;
    private final long initialBackoffMs;
    private final double multiplier;
    private final long maxBackoffMs;

    public NotificationRetryPolicy(
            @Value("${orderlab.retry.max-attempts:5}") int maxAttempts,
            @Value("${orderlab.retry.initial-backoff-ms:5000}") long initialBackoffMs,
            @Value("${orderlab.retry.multiplier:2.0}") double multiplier,
            @Value("${orderlab.retry.max-backoff-ms:60000}") long maxBackoffMs) {
        if (maxAttempts < 1 || initialBackoffMs < 0 || multiplier < 1.0 || maxBackoffMs < initialBackoffMs) {
            throw new IllegalArgumentException("orderlab.retry.*: valores invalidos");
        }
        this.maxAttempts = maxAttempts;
        this.initialBackoffMs = initialBackoffMs;
        this.multiplier = multiplier;
        this.maxBackoffMs = maxBackoffMs;
    }

    /** Ha nova tentativa depois de {@code attemptsMade} tentativas ja feitas? */
    public boolean shouldRetry(int attemptsMade) {
        return attemptsMade < maxAttempts;
    }

    /** Espera antes da proxima tentativa, depois de {@code attemptsMade} (>= 1) tentativas. */
    public Duration backoffAfter(int attemptsMade) {
        double ms = initialBackoffMs * Math.pow(multiplier, Math.max(0, attemptsMade - 1));
        return Duration.ofMillis((long) Math.min(ms, maxBackoffMs));
    }

    public int maxAttempts() {
        return maxAttempts;
    }
}
