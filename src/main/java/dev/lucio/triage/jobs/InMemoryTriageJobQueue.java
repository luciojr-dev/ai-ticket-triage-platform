package dev.lucio.triage.jobs;

import dev.lucio.triage.config.TriageProperties;
import dev.lucio.triage.triage.TriageResult;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Fila assíncrona em memória com backpressure (capacidade limitada),
 * retry com backoff exponencial e dead-letter queue (DLQ).
 *
 * É a abstração executável do desenho de produção: em escala, a mesma
 * interface é implementada sobre SQS/Kafka com workers stateless,
 * visibility timeout e DLQ nativa (ver docs/scaling.md).
 */
@Component
public class InMemoryTriageJobQueue {

    private static final Logger log = LoggerFactory.getLogger(InMemoryTriageJobQueue.class);

    private final TriageJobProcessor processor;
    private final TriageProperties properties;
    private final MeterRegistry meterRegistry;
    private final ArrayBlockingQueue<TriageJob> queue;
    private final Map<String, TriageJob> jobs = new ConcurrentHashMap<>();
    private final List<TriageJob> deadLetters = new CopyOnWriteArrayList<>();
    private ExecutorService workers;

    public InMemoryTriageJobQueue(TriageJobProcessor processor, TriageProperties properties,
                                  MeterRegistry meterRegistry) {
        this.processor = processor;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.queue = new ArrayBlockingQueue<>(Math.max(1, properties.jobs().queueCapacity()));
    }

    @PostConstruct
    void start() {
        int workerCount = Math.max(1, properties.jobs().workers());
        workers = Executors.newFixedThreadPool(workerCount, runnable -> {
            Thread thread = new Thread(runnable, "triage-worker");
            thread.setDaemon(true);
            return thread;
        });
        for (int i = 0; i < workerCount; i++) {
            workers.submit(this::consumeLoop);
        }
        meterRegistry.gauge("triage.jobs.queue.depth", queue, ArrayBlockingQueue::size);
        meterRegistry.gauge("triage.jobs.dlq.size", deadLetters, List::size);
    }

    @PreDestroy
    void stop() {
        if (workers != null) {
            workers.shutdownNow();
        }
    }

    /** Enfileira ou falha rápido (backpressure) se a fila estiver cheia. */
    public TriageJob enqueue(String subject, String body, String requesterEmail) {
        TriageJob job = new TriageJob(UUID.randomUUID().toString(), subject, body, requesterEmail);
        jobs.put(job.getId(), job);
        if (!queue.offer(job)) {
            jobs.remove(job.getId());
            meterRegistry.counter("triage.jobs.rejected").increment();
            throw new QueueFullException("Fila de triagem cheia; tente novamente em instantes.");
        }
        meterRegistry.counter("triage.jobs.enqueued").increment();
        log.info("event=job_enqueued jobId={} depth={}", job.getId(), queue.size());
        return job;
    }

    public TriageJob getJob(String jobId) {
        TriageJob job = jobs.get(jobId);
        if (job == null) {
            throw new NoSuchElementException("Job não encontrado: " + jobId);
        }
        return job;
    }

    public List<TriageJob> deadLetters() {
        return List.copyOf(deadLetters);
    }

    private void consumeLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                TriageJob job = queue.poll(500, TimeUnit.MILLISECONDS);
                if (job != null) {
                    processWithRetry(job);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    void processWithRetry(TriageJob job) {
        int maxAttempts = Math.max(1, properties.jobs().maxAttempts());
        while (true) {
            job.markProcessing();
            try {
                TriageResult result = processor.process(job);
                job.markCompleted(result.ticketId());
                meterRegistry.counter("triage.jobs.completed").increment();
                log.info("event=job_completed jobId={} ticketId={} attempts={}",
                        job.getId(), result.ticketId(), job.getAttempts());
                return;
            } catch (Exception ex) {
                boolean exhausted = job.getAttempts() >= maxAttempts;
                job.markFailed(ex.getMessage(), exhausted);
                if (exhausted) {
                    deadLetters.add(job);
                    meterRegistry.counter("triage.jobs.dlq").increment();
                    log.warn("event=job_dead_lettered jobId={} attempts={} error={}",
                            job.getId(), job.getAttempts(), ex.getMessage());
                    return;
                }
                meterRegistry.counter("triage.jobs.retries").increment();
                long backoffMs = Math.min(5_000, 100L << job.getAttempts());
                log.warn("event=job_retry jobId={} attempt={} backoffMs={} error={}",
                        job.getId(), job.getAttempts(), backoffMs, ex.getMessage());
                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    public static class QueueFullException extends RuntimeException {
        public QueueFullException(String message) {
            super(message);
        }
    }
}
