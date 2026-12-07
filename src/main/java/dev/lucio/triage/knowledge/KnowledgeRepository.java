package dev.lucio.triage.knowledge;

import java.util.List;

public interface KnowledgeRepository {

    void upsert(KnowledgeDocument document, float[] embedding);

    List<RetrievedChunk> search(float[] queryEmbedding, String queryText, int topK);

    long count();
}
