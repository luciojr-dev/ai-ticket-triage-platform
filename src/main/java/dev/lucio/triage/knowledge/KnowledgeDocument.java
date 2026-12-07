package dev.lucio.triage.knowledge;

import dev.lucio.triage.domain.Category;

public record KnowledgeDocument(
        String id,
        String title,
        String content,
        String source,
        Category category) {
}
