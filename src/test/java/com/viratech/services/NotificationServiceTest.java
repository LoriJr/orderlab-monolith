package com.viratech.services;

import com.viratech.clients.NotificationClient;
import com.viratech.dtos.NotificationRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock private NotificationTaskService taskService;
    @Mock private NotificationClient notificationClient;
    @Mock private NotificationPreparer preparer;

    @InjectMocks private NotificationService notificationService;

    private static final Long TASK_ID = 1L;
    private final NotificationRequest request = new NotificationRequest("a@b.com", "content");

    @Test
    @DisplayName("process completes task on successful send")
    void process_success() {
        when(taskService.start(TASK_ID)).thenReturn(request);

        notificationService.process(TASK_ID);

        verify(notificationClient).send(TASK_ID, request);
        verify(taskService).complete(TASK_ID);
        verify(taskService, never()).fail(anyLong(), anyString());
    }

    @Test
    @DisplayName("process fails task with HTTP error code on RestClientResponseException")
    void process_httpError() {
        when(taskService.start(TASK_ID)).thenReturn(request);
        var httpEx = new RestClientResponseException(
                "error", HttpStatusCode.valueOf(500), null, new HttpHeaders(), null, null);
        doThrow(httpEx).when(notificationClient).send(TASK_ID, request);

        notificationService.process(TASK_ID);

        verify(taskService).fail(TASK_ID, "SIMULATOR_HTTP_500");
        verify(taskService, never()).complete(anyLong());
    }

    @Test
    @DisplayName("process fails task with communication error on ResourceAccessException")
    void process_communicationError() {
        when(taskService.start(TASK_ID)).thenReturn(request);
        doThrow(new ResourceAccessException("timeout"))
                .when(notificationClient).send(TASK_ID, request);

        notificationService.process(TASK_ID);

        verify(taskService).fail(TASK_ID, "SIMULATOR_COMMUNICATION_ERROR");
        verify(taskService, never()).complete(anyLong());
    }

    @Test
    @DisplayName("process fails task with generic error on RestClientException")
    void process_genericRestClientError() {
        when(taskService.start(TASK_ID)).thenReturn(request);
        doThrow(new RestClientException("failed"))
                .when(notificationClient).send(TASK_ID, request);

        notificationService.process(TASK_ID);

        verify(taskService).fail(TASK_ID, "SIMULATOR_CALL_FAILED");
        verify(taskService, never()).complete(anyLong());
    }

    @Test
    @DisplayName("processClaimed (B/C) prepares, sends and completes a claimed task without calling start")
    void processClaimed_success() {
        when(taskService.loadRequest(TASK_ID)).thenReturn(request);

        notificationService.processClaimed(TASK_ID);

        var order = inOrder(preparer, notificationClient, taskService);
        order.verify(preparer).prepare(request);
        order.verify(notificationClient).send(TASK_ID, request);
        order.verify(taskService).complete(TASK_ID);
        verify(taskService, never()).start(anyLong());
        verify(taskService, never()).failOrRetry(anyLong(), anyString());
    }

    @Test
    @DisplayName("processClaimed (B/C) sends the failure to the retry policy instead of failing directly")
    void processClaimed_failureGoesToRetryPolicy() {
        when(taskService.loadRequest(TASK_ID)).thenReturn(request);
        when(taskService.failOrRetry(TASK_ID, "SIMULATOR_COMMUNICATION_ERROR")).thenReturn(true);
        doThrow(new ResourceAccessException("timeout"))
                .when(notificationClient).send(TASK_ID, request);

        notificationService.processClaimed(TASK_ID);

        verify(taskService).failOrRetry(TASK_ID, "SIMULATOR_COMMUNICATION_ERROR");
        verify(taskService, never()).fail(anyLong(), anyString());
        verify(taskService, never()).complete(anyLong());
    }

    @Test
    @DisplayName("process (A) does not use the preparation step of B/C")
    void process_doesNotPrepare() {
        when(taskService.start(TASK_ID)).thenReturn(request);

        notificationService.process(TASK_ID);

        verifyNoInteractions(preparer);
    }
}

