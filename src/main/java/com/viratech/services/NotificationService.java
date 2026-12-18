package com.viratech.services;

import com.viratech.clients.NotificationClient;
import com.viratech.dtos.NotificationRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationTaskService taskService;
    private final NotificationClient notificationClient;
    private final NotificationPreparer preparer;

    public void process(Long taskId){
        NotificationRequest request = taskService.start(taskId);

        try{
            notificationClient.send(taskId, request);
        }catch (RestClientResponseException ex) {
            log.warn("Notification HTTP failure: taskId={}, status={}", taskId, ex.getStatusCode().value(), ex);

            taskService.fail(taskId,"SIMULATOR_HTTP_" + ex.getStatusCode().value()
            );
            return;
        }catch (ResourceAccessException ex){
            log.warn("Notification communication failure: taskId={}", taskId, ex);

            taskService.fail(taskId, "SIMULATOR_COMMUNICATION_ERROR");
            return;

        }catch (RestClientException ex){
            log.warn("Notification attempt failed: taskId={}", taskId, ex);

            taskService.fail(taskId, "SIMULATOR_CALL_FAILED");
            return;
        }

        taskService.complete(taskId);
    }

    /**
     * Variantes B e C: processa uma tarefa ja reservada pelo worker (status PROCESSING,
     * tentativa ja contada na reserva). Em caso de falha, a tarefa volta para PENDING
     * com nova tentativa agendada, ate o limite da politica; depois disso, FAILED.
     */
    public void processClaimed(Long taskId){
        NotificationRequest request = taskService.loadRequest(taskId);

        preparer.prepare(request);

        try{
            notificationClient.send(taskId, request);
        }catch (RestClientResponseException ex) {
            log.warn("Notification HTTP failure: taskId={}, status={}", taskId, ex.getStatusCode().value(), ex);

            failOrRetry(taskId, "SIMULATOR_HTTP_" + ex.getStatusCode().value());
            return;
        }catch (ResourceAccessException ex){
            log.warn("Notification communication failure: taskId={}", taskId, ex);

            failOrRetry(taskId, "SIMULATOR_COMMUNICATION_ERROR");
            return;

        }catch (RestClientException ex){
            log.warn("Notification attempt failed: taskId={}", taskId, ex);

            failOrRetry(taskId, "SIMULATOR_CALL_FAILED");
            return;
        }

        taskService.complete(taskId);
    }

    private void failOrRetry(Long taskId, String error){
        boolean retryScheduled = taskService.failOrRetry(taskId, error);

        if(retryScheduled){
            log.info("Notification retry scheduled: taskId={}, error={}", taskId, error);
        }else{
            log.warn("Notification failed after max attempts: taskId={}, error={}", taskId, error);
        }
    }
}
