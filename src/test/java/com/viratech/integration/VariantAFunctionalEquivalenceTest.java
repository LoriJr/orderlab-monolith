package com.viratech.integration;

import com.viratech.clients.NotificationClient;
import com.viratech.dtos.CreateOrderRequest;
import com.viratech.dtos.OrderItemRequest;
import com.viratech.dtos.OrderResponse;
import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.services.OrderService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;

/**
 * Esqueleto da suíte de equivalência funcional parametrizada (documento, seção
 * "Fundamentação dos testes": verificar equivalência funcional e garantias de
 * processamento antes do ensaio de desempenho).
 *
 * <p>Nesta variante A o teste percorre os cenários do simulador (sucesso, HTTP 5xx
 * e indisponibilidade) exercitando o caminho real completo — OrderService →
 * SynchronousNotificationDispatcher → NotificationService → NotificationTaskService →
 * repositório — sobre o PostgreSQL real. O cliente é mockado apenas para provocar as
 * condições que o simulador produz em produção (atraso/falha), sem depender da rede.
 *
 * <p>A parametrização atual é por CENÁRIO. Quando B e C forem implementadas, basta
 * acrescentar a VARIANTE como eixo do {@code @MethodSource} e ativar o dispatcher
 * correspondente ({@code orderlab.variant}); o corpo do teste permanece o mesmo, pois
 * as variantes garantem resultado final equivalente — apenas o momento de conclusão
 * muda (documentado no contrato de {@code NotificationDispatcher}).
 */
class VariantAFunctionalEquivalenceTest extends PostgresTestbase {

    @Autowired private OrderService orderService;
    @Autowired private NotificationTaskRepository taskRepository;

    @MockitoBean private NotificationClient notificationClient;

    /** Condição que o simulador impõe ao envio da notificação. */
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

    @ParameterizedTest(name = "variante A: simulador {0} -> tarefa termina em {1}")
    @MethodSource("scenarios")
    void variantA_endStateMatchesSimulator(SimOutcome outcome,
                                           NotificationStatus expectedStatus,
                                           String expectedLastError) {
        stubSimulator(outcome);

        var request = new CreateOrderRequest("Param Buyer", "param@test.com",
                List.of(new OrderItemRequest("Widget", 2, new BigDecimal("25.00"))));

        OrderResponse created = orderService.createOrder(request);

        // Variante A: o processamento ocorreu no caminho sincrono, entao ao retornar
        // do POST o estado final da tarefa ja esta refletido no banco.
        NotificationTask task = taskRepository.findByOrderIdIn(List.of(created.id())).get(0);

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
