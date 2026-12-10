package com.viratech.dispatch;

import com.viratech.services.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Variante A: processa a notificacao de forma sincrona, antes do retorno da
 * resposta HTTP. Ativa por padrao (matchIfMissing = true); em B e C havera
 * implementacoes proprias selecionadas pela mesma propriedade
 * {@code orderlab.variant}.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "orderlab", name = "variant", havingValue = "A", matchIfMissing = true)
public class SynchronousNotificationDispatcher implements NotificationDispatcher {

    private final NotificationService notificationService;

    @Override
    public void dispatch(Long taskId) {
        notificationService.process(taskId);
    }
}
