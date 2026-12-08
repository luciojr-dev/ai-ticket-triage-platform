package dev.lucio.triage.knowledge;

import java.util.List;

public interface KnowledgeRepository {

    void upsert(KnowledgeDocument document, float[] embedding);

    /** Remove o documento e todos os chunks derivados antes de uma reingestão. */
    void deleteDocument(String documentId);

    List<RetrievedChunk> search(float[] queryEmbedding, String queryText, int topK);

    long count();
}
