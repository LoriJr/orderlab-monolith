package com.viratech.dispatch;

import com.viratech.worker.NotificationWorker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Variante B: a resposta HTTP nao espera a notificacao.
 *
 * <p>Quando {@code dispatch} e chamado, a tarefa ja esta persistida como PENDING e a
 * transacao do pedido ja foi confirmada (contrato de {@link NotificationDispatcher}).
 * Nao ha mais nada a fazer no caminho da requisicao: o {@link NotificationWorker},
 * no mesmo processo, encontra a tarefa no banco e a processa em segundo plano.
 *
 * <p>Na Variante C o dispatcher da API sera o mesmo (nada a fazer); muda apenas onde
 * o worker executa.
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "orderlab", name = "variant", havingValue = "B")
public class BackgroundNotificationDispatcher implements NotificationDispatcher {

    @Override
    public void dispatch(Long taskId) {
        log.debug("Notification task {} left PENDING for the background worker", taskId);
    }
}
