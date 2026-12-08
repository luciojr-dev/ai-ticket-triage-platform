package dev.lucio.triage.jobs;

import dev.lucio.triage.config.TriageProperties;
import dev.lucio.triage.domain.Category;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.domain.TicketStatus;
import dev.lucio.triage.triage.TriageResult;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryTriageJobQueueTest {

    private TriageProperties properties(int capacity, int maxAttempts) {
        return new TriageProperties("memory", 0.62, 4,
                new TriageProperties.Llm("mock",
                        new TriageProperties.OpenAi("", "gpt-4o-mini", "https://api.openai.com/v1"),
                        new TriageProperties.Bedrock("us-east-1", "model")),
                new TriageProperties.Jobs(capacity, 1, maxAttempts),
                new TriageProperties.RateLimit(30, 5),
                new TriageProperties.Security(false, "", ""));
    }

    private TriageResult okResult() {
        return new TriageResult("ticket-1", Category.ACCESS, Priority.MEDIUM,
                TicketStatus.AUTO_SUGGESTED, 0.9, "ok", List.of(), List.of(), List.of(),
                false, "mock", "teste");
    }

    @Test
    void retriesThenCompletes() {
        AtomicInteger calls = new AtomicInteger();
        var queue = new InMemoryTriageJobQueue(job -> {
            if (calls.incrementAndGet() < 3) {
                throw new RuntimeException("falha transitória");
            }
            return okResult();
        }, properties(10, 3), new SimpleMeterRegistry());

        TriageJob job = new TriageJob("job-1", "assunto", "corpo", null);
        queue.processWithRetry(job);

        assertThat(job.getStatus()).isEqualTo(TriageJob.Status.COMPLETED);
        assertThat(job.getAttempts()).isEqualTo(3);
        assertThat(queue.deadLetters()).isEmpty();
    }

    @Test
    void exhaustedAttemptsGoToDlq() {
        var queue = new InMemoryTriageJobQueue(job -> {
            throw new RuntimeException("falha permanente");
        }, properties(10, 2), new SimpleMeterRegistry());

        TriageJob job = new TriageJob("job-2", "assunto", "corpo", null);
        queue.processWithRetry(job);

        assertThat(job.getStatus()).isEqualTo(TriageJob.Status.DLQ);
        assertThat(job.getAttempts()).isEqualTo(2);
        assertThat(queue.deadLetters()).containsExactly(job);
    }

    @Test
    void fullQueueAppliesBackpressure() {
        var queue = new InMemoryTriageJobQueue(job -> okResult(),
                properties(1, 1), new SimpleMeterRegistry());
        queue.enqueue("a", "b", null);
        assertThatThrownBy(() -> queue.enqueue("a", "b", null))
                .isInstanceOf(InMemoryTriageJobQueue.QueueFullException.class);
    }
}
