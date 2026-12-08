package dev.lucio.triage.knowledge;

import dev.lucio.triage.embedding.HashingEmbeddingProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Busca híbrida em memória: similaridade de cosseno do embedding local
 * combinada com overlap lexical (fallback estilo BM25 simplificado).
 * É o modo padrão para rodar sem banco; o profile postgres usa pgvector.
 */
@Repository
@ConditionalOnProperty(name = "triage.storage", havingValue = "memory", matchIfMissing = true)
public class InMemoryKnowledgeRepository implements KnowledgeRepository {

    private record Entry(KnowledgeDocument document, float[] embedding) {
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    @Override
    public void upsert(KnowledgeDocument document, float[] embedding) {
        entries.put(document.id(), new Entry(document, embedding));
    }

    @Override
    public void deleteDocument(String documentId) {
        entries.keySet().removeIf(id -> id.equals(documentId) || id.startsWith(documentId + "#"));
    }

    @Override
    public List<RetrievedChunk> search(float[] queryEmbedding, String queryText, int topK) {
        Set<String> queryTokens = Set.copyOf(HashingEmbeddingProvider.tokenize(queryText));
        return entries.values().stream()
                .map(entry -> {
                    double cosine = Math.max(0, HashingEmbeddingProvider.cosine(queryEmbedding, entry.embedding()));
                    Set<String> docTokens = Set.copyOf(HashingEmbeddingProvider.tokenize(
                            entry.document().title() + " " + entry.document().content()));
                    long overlap = queryTokens.stream().filter(docTokens::contains).count();
                    double lexical = queryTokens.isEmpty() ? 0 : (double) overlap / queryTokens.size();
                    double score = 0.65 * cosine + 0.35 * lexical;
                    KnowledgeDocument doc = entry.document();
                    return new RetrievedChunk(doc.id(), doc.title(), doc.content(), doc.source(), doc.category(), score);
                })
                .filter(chunk -> chunk.score() > 0.05)
                .sorted(Comparator.comparingDouble(RetrievedChunk::score).reversed())
                .limit(topK)
                .toList();
    }

    @Override
    public long count() {
        return entries.size();
    }
}
