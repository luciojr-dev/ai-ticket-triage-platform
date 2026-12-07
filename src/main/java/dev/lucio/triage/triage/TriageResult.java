package dev.lucio.triage.triage;

import dev.lucio.triage.domain.Category;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.domain.TicketStatus;
import dev.lucio.triage.knowledge.RetrievedChunk;

import java.util.List;

public record TriageResult(
        String ticketId,
        Category category,
        Priority priority,
        TicketStatus status,
        double confidence,
        String suggestedResponse,
        List<String> citations,
        List<RetrievedChunk> retrievedChunks,
        List<String> guardrailFlags,
        boolean needsHumanReview,
        String provider,
        String rationale) {
}
