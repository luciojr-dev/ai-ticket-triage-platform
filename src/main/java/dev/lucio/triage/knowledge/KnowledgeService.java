package dev.lucio.triage.knowledge;

import dev.lucio.triage.embedding.EmbeddingProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Ingestão com chunking, busca híbrida e reranking leve por diversidade. */
@Service
public class KnowledgeService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeService.class);
    private static final int MAX_CHUNK_CHARS = 800;
    private static final int MAX_CACHE_ENTRIES = 256;

    private final KnowledgeRepository repository;
    private final EmbeddingProvider embeddingProvider;
    private final java.util.Map<String, List<RetrievedChunk>> searchCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    public KnowledgeService(KnowledgeRepository repository, EmbeddingProvider embeddingProvider) {
        this.repository = repository;
        this.embeddingProvider = embeddingProvider;
    }

    /** Ingere um documento, quebrando em chunks citáveis (id, id#2, ...). Retorna nº de chunks. */
    public int ingest(KnowledgeDocument document) {
        List<String> chunks = chunk(document.content());
        // Reingestão substitui a versão anterior inteira; sem isso, chunks
        // antigos continuariam citáveis após uma edição que encurta o texto.
        repository.deleteDocument(document.id());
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
        int boundedTopK = Math.min(Math.max(topK, 1), 20);
        String cacheKey = boundedTopK + ":" + sha256(query.toLowerCase(Locale.ROOT).trim());
        List<RetrievedChunk> cached = searchCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        int candidateK = Math.min(60, boundedTopK * 3);
        List<RetrievedChunk> candidates = repository.search(
                embeddingProvider.embed(query), query, candidateK);
        List<RetrievedChunk> result = rerank(candidates, boundedTopK);
        if (searchCache.size() >= MAX_CACHE_ENTRIES) {
            searchCache.clear();
        }
        searchCache.put(cacheKey, result);
        return result;
    }

    public long count() {
        return repository.count();
    }

    /**
     * Reranking determinístico: preserva relevância, mas penaliza chunks
     * adicionais do mesmo documento para o contexto não virar uma única fonte.
     * Não substitui um cross-encoder; é uma melhoria explicável e sem custo.
     */
    static List<RetrievedChunk> rerank(List<RetrievedChunk> candidates, int topK) {
        List<RetrievedChunk> remaining = new ArrayList<>(candidates);
        List<RetrievedChunk> selected = new ArrayList<>();
        Set<String> selectedDocuments = new HashSet<>();
        while (!remaining.isEmpty() && selected.size() < topK) {
            RetrievedChunk best = remaining.stream()
                    .max(Comparator.comparingDouble(chunk -> adjustedScore(chunk, selectedDocuments)))
                    .orElseThrow();
            remaining.remove(best);
            selected.add(best);
            selectedDocuments.add(baseDocumentId(best.documentId()));
        }
        return List.copyOf(selected);
    }

    private static double adjustedScore(RetrievedChunk chunk, Set<String> selectedDocuments) {
        double penalty = selectedDocuments.contains(baseDocumentId(chunk.documentId())) ? 0.08 : 0;
        return chunk.score() - penalty;
    }

    private static String baseDocumentId(String documentId) {
        int separator = documentId.indexOf('#');
        return separator < 0 ? documentId : documentId.substring(0, separator);
    }

    static List<String> chunk(String content) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : content.split("\\n\\s*\\n")) {
            for (String piece : splitLongParagraph(paragraph.trim())) {
                if (piece.isEmpty()) {
                    continue;
                }
                if (current.length() + piece.length() + 2 > MAX_CHUNK_CHARS && !current.isEmpty()) {
                    chunks.add(current.toString().trim());
                    current = new StringBuilder();
                }
                if (!current.isEmpty()) {
                    current.append("\n\n");
                }
                current.append(piece);
            }
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString().trim());
        }
        return chunks.isEmpty() ? List.of(content) : chunks;
    }

    private static List<String> splitLongParagraph(String paragraph) {
        if (paragraph.length() <= MAX_CHUNK_CHARS) {
            return List.of(paragraph);
        }
        List<String> pieces = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : paragraph.split("\\s+")) {
            if (word.length() > MAX_CHUNK_CHARS) {
                if (!current.isEmpty()) {
                    pieces.add(current.toString());
                    current = new StringBuilder();
                }
                for (int i = 0; i < word.length(); i += MAX_CHUNK_CHARS) {
                    pieces.add(word.substring(i, Math.min(word.length(), i + MAX_CHUNK_CHARS)));
                }
                continue;
            }
            if (current.length() + word.length() + 1 > MAX_CHUNK_CHARS && !current.isEmpty()) {
                pieces.add(current.toString());
                current = new StringBuilder();
            }
            if (!current.isEmpty()) {
                current.append(' ');
            }
            current.append(word);
        }
        if (!current.isEmpty()) {
            pieces.add(current.toString());
        }
        return pieces;
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 indisponível", ex);
        }
    }
}
