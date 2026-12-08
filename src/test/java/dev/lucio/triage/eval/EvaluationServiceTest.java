package dev.lucio.triage.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.lucio.triage.ai.MockLlmProvider;
import dev.lucio.triage.config.TriageProperties;
import dev.lucio.triage.domain.Category;
import dev.lucio.triage.embedding.HashingEmbeddingProvider;
import dev.lucio.triage.guardrails.GuardrailService;
import dev.lucio.triage.knowledge.InMemoryKnowledgeRepository;
import dev.lucio.triage.knowledge.KnowledgeDocument;
import dev.lucio.triage.knowledge.KnowledgeService;
import dev.lucio.triage.ticket.InMemoryTicketRepository;
import dev.lucio.triage.triage.TriageService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluationServiceTest {

    @Test
    void evaluationProducesMetrics() {
        KnowledgeService knowledge = new KnowledgeService(
                new InMemoryKnowledgeRepository(), new HashingEmbeddingProvider());
        knowledge.ingest(new KnowledgeDocument("kb-senha", "Redefinição de senha",
                "Para redefinir a senha, clique em esqueci minha senha no login.",
                "teste", Category.ACCESS));
        TriageProperties properties = new TriageProperties("memory", 0.62, 4,
                new TriageProperties.Llm("mock",
                        new TriageProperties.OpenAi("", "gpt-4o-mini", "https://api.openai.com/v1"),
                        new TriageProperties.Bedrock("us-east-1", "model")),
                new TriageProperties.Jobs(200, 2, 3),
                new TriageProperties.RateLimit(30, 5),
                new TriageProperties.Security(false, "", ""));
        TriageService triage = new TriageService(new GuardrailService(), knowledge,
                new MockLlmProvider(), new InMemoryTicketRepository(), properties,
                new SimpleMeterRegistry(),
                new dev.lucio.triage.idempotency.InMemoryIdempotencyStore(),
                new com.fasterxml.jackson.databind.ObjectMapper());

        var report = new EvaluationService(triage, new ObjectMapper()).run();

        assertThat(report.totalCases()).isEqualTo(12);
        assertThat(report.categoryAccuracy()).isBetween(0.0, 1.0);
        assertThat(report.escalationRecall()).isBetween(0.0, 1.0);
        assertThat(report.cases()).hasSize(12);
    }
}
