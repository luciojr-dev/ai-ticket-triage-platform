package dev.lucio.triage.ai;

import dev.lucio.triage.domain.Category;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.knowledge.RetrievedChunk;

import java.util.List;

/**
 * Abstração do modelo de linguagem. O provider padrão é o mock determinístico;
 * OpenAI e AWS Bedrock entram por configuração, sem mudar o restante do sistema.
 */
public interface LlmProvider {

    String name();

    LlmClassification classify(String subject, String sanitizedBody, List<RetrievedChunk> context);

    record LlmClassification(
            Category category,
            Priority priority,
            double confidence,
            String suggestedResponse,
            String rationale) {
    }
}
