package com.viratech.integration;

import com.viratech.clients.NotificationClient;
import com.viratech.dispatch.BackgroundNotificationDispatcher;
import com.viratech.dispatch.NotificationDispatcher;
import com.viratech.dtos.CreateOrderRequest;
import com.viratech.dtos.OrderItemRequest;
import com.viratech.dtos.OrderResponse;
import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.services.OrderService;
import com.viratech.worker.NotificationWorker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;

/**
 * Equivalencia funcional da Variante B: os mesmos cenarios do simulador de
 * {@link VariantAFunctionalEquivalenceTest} (sucesso, HTTP 5xx e indisponibilidade),
 * pelo caminho real completo — OrderService → BackgroundNotificationDispatcher →
 * NotificationWorker → NotificationService → NotificationTaskService → repositorio —
 * sobre o PostgreSQL real.
 *
 * <p>Diferenca esperada em relacao a A: ao retornar do POST a tarefa ainda nao
 * terminou; o teste espera o estado final. O estado final deve ser o mesmo da A.
 *
 * <p>Novas tentativas encurtadas (2 tentativas, 50 ms) para o teste nao esperar os
 * 75 s do protocolo. O contexto e descartado ao fim da classe para o worker parar e
 * nao processar tarefas de outras suites que compartilham o banco.
 */
@TestPropertySource(properties = {
        "orderlab.variant=B",
        "orderlab.retry.max-attempts=2",
        "orderlab.retry.initial-backoff-ms=50",
        "orderlab.retry.max-backoff-ms=50",
        "orderlab.worker.poll-interval-ms=20"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class VariantBFunctionalEquivalenceTest extends PostgresTestbase {

    private static final Duration TERMINAL_TIMEOUT = Duration.ofSeconds(10);

    @Autowired private OrderService orderService;
    @Autowired private NotificationTaskRepository taskRepository;
    @Autowired private NotificationDispatcher dispatcher;
    @Autowired private NotificationWorker worker;

    @MockitoBean private NotificationClient notificationClient;

    /** Condicao que o simulador impoe ao envio da notificacao. */
    enum SimOutcome {
        SUCCESS,
        HTTP_FAILURE,
        UNREACHABLE
    }

    static Stream<Arguments> scenarios() {
        return Stream.of(
                Arguments.of(SimOutcome.SUCCESS, NotificationStatus.COMPLETED, null),
                Arguments.of(SimOutcome.HTTP_FAILURE, NotificationStatus.FAILED, "SIMULATOR_HTTP_503"),
                Arguments.of(SimOutcome.UNREACHABLE, NotificationStatus.FAILED, "SIMULATOR_COMMUNICATION_ERROR")
        );
    }

    @Test
    @DisplayName("variante B: dispatcher em segundo plano e worker em execucao")
    void variantB_contextRunsBackgroundWorker() {
        assertThat(dispatcher).isInstanceOf(BackgroundNotificationDispatcher.class);
        assertThat(worker.isRunning()).isTrue();
    }

    @ParameterizedTest(name = "variante B: simulador {0} -> tarefa termina em {1}")
    @MethodSource("scenarios")
    void variantB_endStateMatchesSimulator(SimOutcome outcome,
                                           NotificationStatus expectedStatus,
                                           String expectedLastError) {
        stubSimulator(outcome);

        var request = new CreateOrderRequest("Param Buyer", "param@test.com",
                List.of(new OrderItemRequest("Widget", 2, new BigDecimal("25.00"))));

        OrderResponse created = orderService.createOrder(request);

        // Variante B: o processamento ocorre em segundo plano; espera o estado final.
        NotificationTask task = await()
                .atMost(TERMINAL_TIMEOUT)
                .pollInterval(Duration.ofMillis(50))
                .until(() -> taskRepository.findByOrderIdIn(List.of(created.id())).get(0),
                        t -> t.getStatus() == NotificationStatus.COMPLETED || t.getStatus() == NotificationStatus.FAILED);

        assertThat(task.getStatus()).isEqualTo(expectedStatus);
        if (expectedLastError != null) {
            assertThat(task.getLastError()).isEqualTo(expectedLastError);
        } else {
            assertThat(task.getCompletedAt()).isNotNull();
        }
    }

    private void stubSimulator(SimOutcome outcome) {
        switch (outcome) {
            case SUCCESS -> doNothing().when(notificationClient).send(any(), any());
            case HTTP_FAILURE -> doThrow(new RestClientResponseException(
                    "simulated 503", HttpStatus.SERVICE_UNAVAILABLE, null,
                    new HttpHeaders(), null, null))
                    .when(notificationClient).send(any(), any());
            case UNREACHABLE -> doThrow(new ResourceAccessException("simulator unreachable"))
                    .when(notificationClient).send(any(), any());
        }
    }
}
