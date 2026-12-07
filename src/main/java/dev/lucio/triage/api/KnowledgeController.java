package dev.lucio.triage.api;

import dev.lucio.triage.domain.Category;
import dev.lucio.triage.knowledge.KnowledgeDocument;
import dev.lucio.triage.knowledge.KnowledgeService;
import dev.lucio.triage.knowledge.RetrievedChunk;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/knowledge")
@Tag(name = "Base de conhecimento (RAG)")
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    public record IngestRequest(
            @NotBlank String id,
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 20000) String content,
            @NotBlank String source,
            @NotNull Category category) {
    }

    @PostMapping("/documents")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ingerir documento na base de conhecimento (com chunking)")
    public Map<String, Object> ingest(@Valid @RequestBody IngestRequest request) {
        int chunks = knowledgeService.ingest(new KnowledgeDocument(
                request.id(), request.title(), request.content(), request.source(), request.category()));
        return Map.of("documentId", request.id(), "chunks", chunks, "totalDocuments", knowledgeService.count());
    }

    @GetMapping("/search")
    @Operation(summary = "Buscar trechos relevantes (semântica/híbrida ou pgvector)")
    public List<RetrievedChunk> search(@RequestParam String q,
                                       @RequestParam(defaultValue = "4") int topK) {
        return knowledgeService.search(q, Math.min(Math.max(topK, 1), 20));
    }
}
