package com.viratech.worker;

import com.viratech.services.NotificationService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Worker de notificacoes em segundo plano (Variante B: dentro do processo da API).
 *
 * <p>Uma thread de busca reserva tarefas no banco ({@link NotificationTaskClaimer}) e
 * as entrega a um conjunto fixo de {@code orderlab.worker.concurrency} threads. O
 * semaforo garante que nunca ha mais tarefas em envio que threads: e o limite de
 * processamento simultaneo, o mesmo que a Variante C deve usar.
 *
 * <p>Nao ha sinal da requisicao HTTP para o worker: a tarefa PENDING persistida na
 * mesma transacao do pedido e o unico canal. Assim a Variante C pode executar este
 * mesmo codigo num processo separado, mudando so a topologia, e a comparacao B-C
 * isola o efeito da extracao. O custo e um atraso de ate
 * {@code orderlab.worker.poll-interval-ms} quando a fila esta vazia.
 *
 * <p>Recuperacao: se o processo cair com tarefas em envio, elas ficam PROCESSING e
 * sao reservadas de novo quando a reserva vence ({@code orderlab.worker.lease-timeout-ms}).
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "orderlab", name = "variant", havingValue = "B")
public class NotificationWorker implements SmartLifecycle {

    private final NotificationTaskClaimer claimer;
    private final NotificationService notificationService;
    private final int concurrency;
    private final long pollIntervalMs;
    private final Duration lease;
    private final long shutdownTimeoutMs;

    private final Semaphore slots;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final Counter claimed;
    private final Counter errors;

    private volatile boolean running;
    private ExecutorService executor;
    private Thread poller;

    public NotificationWorker(
            NotificationTaskClaimer claimer,
            NotificationService notificationService,
            ObjectProvider<MeterRegistry> meterRegistry,
            @Value("${orderlab.worker.concurrency:16}") int concurrency,
            @Value("${orderlab.worker.poll-interval-ms:100}") long pollIntervalMs,
            @Value("${orderlab.worker.lease-timeout-ms:60000}") long leaseTimeoutMs,
            @Value("${orderlab.worker.shutdown-timeout-ms:10000}") long shutdownTimeoutMs) {
        if (concurrency < 1 || pollIntervalMs < 1 || leaseTimeoutMs < 1 || shutdownTimeoutMs < 0) {
            throw new IllegalArgumentException("orderlab.worker.*: valores invalidos");
        }
        this.claimer = claimer;
        this.notificationService = notificationService;
        this.concurrency = concurrency;
        this.pollIntervalMs = pollIntervalMs;
        this.lease = Duration.ofMillis(leaseTimeoutMs);
        this.shutdownTimeoutMs = shutdownTimeoutMs;
        this.slots = new Semaphore(concurrency);

        MeterRegistry registry = meterRegistry.getIfAvailable();
        if (registry != null) {
            Gauge.builder("orderlab.worker.inflight", inFlight, AtomicInteger::get)
                    .description("Tarefas de notificacao em envio")
                    .register(registry);
            Gauge.builder("orderlab.worker.concurrency", () -> concurrency)
                    .description("Limite de envios simultaneos")
                    .register(registry);
            claimed = Counter.builder("orderlab.worker.claimed").description("Tarefas reservadas").register(registry);
            errors = Counter.builder("orderlab.worker.errors").description("Erros inesperados no worker").register(registry);
        } else {
            claimed = null;
            errors = null;
        }
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        AtomicInteger n = new AtomicInteger();
        executor = Executors.newFixedThreadPool(concurrency, r -> {
            Thread t = new Thread(r, "notification-worker-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        running = true;
        poller = new Thread(this::pollLoop, "notification-poller");
        poller.setDaemon(true);
        poller.start();
        log.info("Notification worker started: concurrency={}, pollIntervalMs={}, leaseMs={}",
                concurrency, pollIntervalMs, lease.toMillis());
    }

    private void pollLoop() {
        while (running) {
            int permits = 0;
            try {
                slots.acquire();
                permits = 1;
                while (permits < concurrency && slots.tryAcquire()) {
                    permits++;
                }
                List<Long> ids = claimer.claim(permits, lease);
                if (claimed != null) {
                    claimed.increment(ids.size());
                }
                slots.release(permits - ids.size());
                permits = 0;
                for (Long id : ids) {
                    inFlight.incrementAndGet();
                    executor.execute(() -> processOne(id));
                }
                if (ids.isEmpty()) {
                    Thread.sleep(pollIntervalMs);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                slots.release(permits);
                return;
            } catch (DataAccessException ex) {
                // Banco indisponivel: espera e tenta de novo; nada foi reservado.
                slots.release(permits);
                log.warn("Notification worker could not claim tasks: {}", ex.getMessage());
                count(errors);
                sleepQuietly(Math.max(pollIntervalMs, 1000));
            } catch (RuntimeException ex) {
                slots.release(permits);
                log.error("Notification worker poll failed", ex);
                count(errors);
                sleepQuietly(Math.max(pollIntervalMs, 1000));
            }
        }
    }

    private void processOne(Long taskId) {
        try {
            notificationService.processClaimed(taskId);
        } catch (RuntimeException ex) {
            // A tarefa fica PROCESSING e volta a ser reservada quando a reserva vencer.
            log.error("Notification task {} left for lease recovery", taskId, ex);
            count(errors);
        } finally {
            inFlight.decrementAndGet();
            slots.release();
        }
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        poller.interrupt();
        executor.shutdown();
        try {
            if (!executor.awaitTermination(shutdownTimeoutMs, TimeUnit.MILLISECONDS)) {
                log.warn("Notification worker stopped with {} tasks in flight; they will be recovered by lease", inFlight.get());
                executor.shutdownNow();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
        log.info("Notification worker stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Para antes do pool de conexoes e do servidor web serem encerrados. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 1000;
    }

    public int inFlight() {
        return inFlight.get();
    }

    private static void count(Counter counter) {
        if (counter != null) {
            counter.increment();
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
