package dev.lucio.triage.knowledge;

import dev.lucio.triage.domain.Category;

public record RetrievedChunk(
        String documentId,
        String title,
        String content,
        String source,
        Category category,
        double score) {
}
