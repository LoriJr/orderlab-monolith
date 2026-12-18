package com.viratech.services;

import com.viratech.dtos.NotificationRequest;
import com.viratech.dtos.NotificationTaskResponse;
import com.viratech.enums.NotificationStatus;
import com.viratech.exceptions.ResourceNotFoundException;
import com.viratech.mappers.NotificationMapper;
import com.viratech.models.NotificationTask;
import com.viratech.repositories.NotificationTaskRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class NotificationTaskService {

    private final NotificationTaskRepository repository;
    private final NotificationMapper notificationMapper;
    private final NotificationRetryPolicy retryPolicy;

    @Transactional
    public NotificationRequest start(Long taskId){
        NotificationTask task = findTask(taskId);

        if(task.getStatus() != NotificationStatus.PENDING){
            throw new RuntimeException("Task is not pending");
        }

        task.setStatus(NotificationStatus.PROCESSING);
        task.setAttempts(task.getAttempts() + 1);
        task.setStartedAt(Instant.now());
        task.setLastError(null);

        return new NotificationRequest(
                task.getConsumerEmail(),
                task.getContent()
        );
    }

    @Transactional
    public void complete(Long taskId) {
        NotificationTask task = findTask(taskId);

        task.setStatus(NotificationStatus.COMPLETED);
        task.setCompletedAt(Instant.now());
        task.setLastError(null);
    }

    @Transactional
    public void fail(Long taskId, String error) {
        NotificationTask task = findTask(taskId);

        task.setStatus(NotificationStatus.FAILED);
        task.setLastError(error);
    }


    private NotificationTask findTask(Long taskId) {
        return repository.findById(taskId)
                .orElseThrow(
                        ()-> new ResourceNotFoundException(
                                "Task not found: " + taskId
                        )
                );
    }

    /**
     * Variantes B e C: le os dados de envio de uma tarefa ja reservada pelo worker
     * (status PROCESSING, tentativa ja contada na reserva).
     */
    @Transactional
    public NotificationRequest loadRequest(Long taskId){
        NotificationTask task = findTask(taskId);

        return new NotificationRequest(
                task.getConsumerEmail(),
                task.getContent()
        );
    }

    /**
     * Variantes B e C: depois de uma falha, agenda nova tentativa (PENDING com
     * {@code next_attempt_at}) ou, se as tentativas acabaram, termina em FAILED.
     *
     * @return true se uma nova tentativa foi agendada
     */
    @Transactional
    public boolean failOrRetry(Long taskId, String error) {
        NotificationTask task = findTask(taskId);
        task.setLastError(error);

        if(retryPolicy.shouldRetry(task.getAttempts())){
            task.setStatus(NotificationStatus.PENDING);
            task.setNextAttemptAt(Instant.now().plus(retryPolicy.backoffAfter(task.getAttempts())));
            return true;
        }

        task.setStatus(NotificationStatus.FAILED);
        return false;
    }

    @Transactional
    public NotificationTaskResponse findByOrderId(Long orderId){
        NotificationTask task = repository.findByOrderId(orderId)
                .orElseThrow(()-> new ResourceNotFoundException(
                        "Notification not found by orderId: " + orderId
                ));

        return notificationMapper.notificationResponseDto(task);
    }


}
