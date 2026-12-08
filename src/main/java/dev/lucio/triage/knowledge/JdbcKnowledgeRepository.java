package dev.lucio.triage.knowledge;

import dev.lucio.triage.domain.Category;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Busca híbrida em PostgreSQL: pgvector (cosseno/HNSW) + full-text em
 * português. Ativado com o profile "postgres" / TRIAGE_STORAGE=postgres.
 */
@Repository
@ConditionalOnProperty(name = "triage.storage", havingValue = "postgres")
public class JdbcKnowledgeRepository implements KnowledgeRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcKnowledgeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void upsert(KnowledgeDocument document, float[] embedding) {
        jdbcTemplate.update("""
                INSERT INTO knowledge_documents (id, title, content, source, category, embedding)
                VALUES (?, ?, ?, ?, ?, ?::vector)
                ON CONFLICT (id) DO UPDATE SET
                    title = EXCLUDED.title,
                    content = EXCLUDED.content,
                    source = EXCLUDED.source,
                    category = EXCLUDED.category,
                    embedding = EXCLUDED.embedding
                """,
                document.id(), document.title(), document.content(), document.source(),
                document.category().name(), toVectorLiteral(embedding));
    }

    @Override
    public void deleteDocument(String documentId) {
        String escaped = documentId.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        jdbcTemplate.update(
                "DELETE FROM knowledge_documents WHERE id = ? OR id LIKE ? ESCAPE '\\'",
                documentId, escaped + "#%");
    }

    @Override
    public List<RetrievedChunk> search(float[] queryEmbedding, String queryText, int topK) {
        String vector = toVectorLiteral(queryEmbedding);
        return jdbcTemplate.query("""
                WITH scored AS (
                    SELECT id, title, content, source, category,
                           GREATEST(0, 1 - (embedding <=> ?::vector)) AS vector_score,
                           LEAST(1, ts_rank_cd(
                               to_tsvector('portuguese', title || ' ' || content),
                               plainto_tsquery('portuguese', ?)) * 4) AS lexical_score
                    FROM knowledge_documents
                )
                SELECT id, title, content, source, category,
                       (0.65 * vector_score + 0.35 * lexical_score) AS score
                FROM scored
                WHERE (0.65 * vector_score + 0.35 * lexical_score) > 0.05
                ORDER BY score DESC
                LIMIT ?
                """,
                (rs, rowNum) -> new RetrievedChunk(
                        rs.getString("id"),
                        rs.getString("title"),
                        rs.getString("content"),
                        rs.getString("source"),
                        Category.valueOf(rs.getString("category")),
                        rs.getDouble("score")),
                vector, queryText, topK);
    }

    @Override
    public long count() {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM knowledge_documents", Long.class);
        return count == null ? 0 : count;
    }

    static String toVectorLiteral(float[] embedding) {
        return IntStream.range(0, embedding.length)
                .mapToObj(i -> Float.toString(embedding[i]))
                .collect(Collectors.joining(",", "[", "]"));
    }
}
