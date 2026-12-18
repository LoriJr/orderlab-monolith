package com.viratech.services;

import com.viratech.dtos.NotificationRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Preparacao local da notificacao, executada no processo que processa a tarefa
 * (A e B: a propria API; C: o servico de notificacao).
 *
 * <p>O trabalho computacional e sintetico e configuravel
 * ({@code orderlab.notification.cpu-work-iterations}): cada iteracao aplica SHA-256
 * sobre o resultado anterior. Com 0 (padrao) nao ha custo. E o cenario de CPU alta
 * da H2; o valor e calibrado no piloto para um custo em milissegundos, e o mesmo
 * valor e usado em B e C. O conteudo da notificacao nao e alterado, para manter o
 * resultado final equivalente entre as variantes.
 */
@Component
public class NotificationPreparer {

    private final int iterations;

    /** Evita que o JIT elimine o calculo por nao ter efeito observavel. */
    @SuppressWarnings("unused")
    private volatile byte sink;

    public NotificationPreparer(
            @Value("${orderlab.notification.cpu-work-iterations:0}") int iterations) {
        if (iterations < 0) {
            throw new IllegalArgumentException("orderlab.notification.cpu-work-iterations must not be negative");
        }
        this.iterations = iterations;
    }

    public void prepare(NotificationRequest request) {
        if (iterations == 0) {
            return;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] value = (request.consumerEmail() + "|" + request.content()).getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < iterations; i++) {
                value = digest.digest(value);
            }
            sink = value[0];
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 indisponivel", ex);
        }
    }

    public int iterations() {
        return iterations;
    }
}
