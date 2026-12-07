package dev.lucio.triage.knowledge;

import dev.lucio.triage.embedding.EmbeddingProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Ingestão com chunking simples por parágrafos e busca semântica/híbrida. */
@Service
public class KnowledgeService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeService.class);
    private static final int MAX_CHUNK_CHARS = 800;

    private final KnowledgeRepository repository;
    private final EmbeddingProvider embeddingProvider;
    private final java.util.Map<String, List<RetrievedChunk>> searchCache =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final int MAX_CACHE_ENTRIES = 256;

    public KnowledgeService(KnowledgeRepository repository, EmbeddingProvider embeddingProvider) {
        this.repository = repository;
        this.embeddingProvider = embeddingProvider;
    }

    /** Ingere um documento, quebrando em chunks citáveis (id, id#2, ...). Retorna nº de chunks. */
    public int ingest(KnowledgeDocument document) {
        List<String> chunks = chunk(document.content());
        for (int i = 0; i < chunks.size(); i++) {
            String chunkId = i == 0 ? document.id() : document.id() + "#" + (i + 1);
            KnowledgeDocument chunk = new KnowledgeDocument(
                    chunkId, document.title(), chunks.get(i), document.source(), document.category());
            repository.upsert(chunk, embeddingProvider.embed(chunk.title() + " " + chunk.content()));
        }
        searchCache.clear();
        log.info("event=knowledge_ingested documentId={} chunks={}", document.id(), chunks.size());
        return chunks.size();
    }

    public List<RetrievedChunk> search(String query, int topK) {
        String cacheKey = topK + ":" + query.toLowerCase(java.util.Locale.ROOT).trim();
        List<RetrievedChunk> cached = searchCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        List<RetrievedChunk> result = repository.search(embeddingProvider.embed(query), query, topK);
        if (searchCache.size() < MAX_CACHE_ENTRIES) {
            searchCache.put(cacheKey, result);
        }
        return result;
    }

    public long count() {
        return repository.count();
    }

    static List<String> chunk(String content) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : content.split("\\n\\s*\\n")) {
            String trimmed = paragraph.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (current.length() + trimmed.length() > MAX_CHUNK_CHARS && !current.isEmpty()) {
                chunks.add(current.toString().trim());
                current = new StringBuilder();
            }
            if (!current.isEmpty()) {
                current.append("\n\n");
            }
            current.append(trimmed);
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString().trim());
        }
        return chunks.isEmpty() ? List.of(content) : chunks;
    }
}
