package dev.lucio.triage.triage;

import dev.lucio.triage.ai.LlmProvider;
import dev.lucio.triage.config.TriageProperties;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.domain.TicketStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.lucio.triage.guardrails.GuardrailService;
import dev.lucio.triage.idempotency.IdempotencyStore;
import dev.lucio.triage.knowledge.KnowledgeService;
import dev.lucio.triage.knowledge.RetrievedChunk;
import dev.lucio.triage.ticket.Ticket;
import dev.lucio.triage.ticket.TicketRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Pipeline de triagem: guardrails -> RAG -> classificação (LLM) ->
 * confiança calibrada -> human-in-the-loop quando necessário.
 */
@Service
public class TriageService {

    private static final Logger log = LoggerFactory.getLogger(TriageService.class);

    private final GuardrailService guardrails;
    private final KnowledgeService knowledgeService;
    private final LlmProvider llmProvider;
    private final TicketRepository ticketRepository;
    private final TriageProperties properties;
    private final MeterRegistry meterRegistry;
    private final IdempotencyStore idempotencyStore;
    private final ObjectMapper objectMapper;

    public TriageService(GuardrailService guardrails, KnowledgeService knowledgeService,
                         LlmProvider llmProvider, TicketRepository ticketRepository,
                         TriageProperties properties, MeterRegistry meterRegistry,
                         IdempotencyStore idempotencyStore, ObjectMapper objectMapper) {
        this.guardrails = guardrails;
        this.knowledgeService = knowledgeService;
        this.llmProvider = llmProvider;
        this.ticketRepository = ticketRepository;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.idempotencyStore = idempotencyStore;
        this.objectMapper = objectMapper;
    }

    /**
     * Triagem idempotente: com a mesma Idempotency-Key, retorna a resposta
     * original sem reprocessar nem duplicar o chamado.
     */
    public TriageResult triageIdempotent(String idempotencyKey, String subject, String body,
                                         String requesterEmail) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return triage(subject, body, requesterEmail);
        }
        var existing = idempotencyStore.findResponse(idempotencyKey);
        if (existing.isPresent()) {
            meterRegistry.counter("triage.idempotent_replays").increment();
            try {
                return objectMapper.readValue(existing.get(), TriageResult.class);
            } catch (Exception ex) {
                throw new IllegalStateException("Resposta idempotente corrompida", ex);
            }
        }
        TriageResult result = triage(subject, body, requesterEmail);
        try {
            idempotencyStore.saveResponse(idempotencyKey, objectMapper.writeValueAsString(result));
        } catch (Exception ex) {
            log.warn("event=idempotency_save_failed key={} error={}", idempotencyKey, ex.getMessage());
        }
        return result;
    }

    public TriageResult triage(String subject, String body, String requesterEmail) {
        return triage(subject, body, requesterEmail, true);
    }

    public TriageResult triage(String subject, String body, String requesterEmail, boolean persist) {
        GuardrailService.GuardrailResult subjectGuard = guardrails.inspect(subject);
        GuardrailService.GuardrailResult bodyGuard = guardrails.inspect(body);
        List<String> flags = new java.util.ArrayList<>(subjectGuard.flags());
        bodyGuard.flags().forEach(flag -> {
            if (!flags.contains(flag)) {
                flags.add(flag);
            }
        });

        String query = subjectGuard.sanitizedText() + " " + bodyGuard.sanitizedText();
        List<RetrievedChunk> chunks = knowledgeService.search(query, properties.retrievalTopK());

        LlmProvider.LlmClassification classification = llmProvider.classify(
                subjectGuard.sanitizedText(), bodyGuard.sanitizedText(), chunks);

        double topScore = chunks.isEmpty() ? 0 : chunks.get(0).score();
        double confidence = 0.55 * classification.confidence() + 0.45 * Math.min(1.0, topScore + 0.25);
        if (flags.contains("PROMPT_INJECTION_SUSPECTED")) {
            confidence = Math.min(confidence, 0.30);
        }
        confidence = Math.round(confidence * 100.0) / 100.0;

        boolean needsHumanReview = confidence < properties.confidenceThreshold()
                || chunks.isEmpty()
                || flags.contains("PROMPT_INJECTION_SUSPECTED")
                || classification.priority() == Priority.CRITICAL
                || classification.priority() == Priority.HIGH;

        TicketStatus status = needsHumanReview ? TicketStatus.PENDING_REVIEW : TicketStatus.AUTO_SUGGESTED;
        List<String> citations = chunks.stream().map(RetrievedChunk::documentId).distinct().toList();
        String ticketId = UUID.randomUUID().toString();
        Instant now = Instant.now();

        if (persist) {
            ticketRepository.save(new Ticket(
                    ticketId, subject, bodyGuard.sanitizedText(), requesterEmail,
                    classification.category(), classification.priority(), status, confidence,
                    classification.suggestedResponse(), citations, flags, needsHumanReview, now, now));
        }

        meterRegistry.counter("triage.total",
                "category", classification.category().name(),
                "status", status.name(),
                "provider", llmProvider.name()).increment();
        meterRegistry.summary("triage.confidence").record(confidence);
        log.info("event=triage_completed ticketId={} category={} priority={} confidence={} needsHumanReview={} provider={} flags={}",
                ticketId, classification.category(), classification.priority(), confidence,
                needsHumanReview, llmProvider.name(), flags);

        return new TriageResult(ticketId, classification.category(), classification.priority(), status,
                confidence, classification.suggestedResponse(), citations, chunks, flags,
                needsHumanReview, llmProvider.name(), classification.rationale());
    }

    public Ticket review(String ticketId, String action, String finalResponse) {
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new java.util.NoSuchElementException("Chamado não encontrado: " + ticketId));
        TicketStatus newStatus = switch (action.toUpperCase()) {
            case "APPROVE" -> TicketStatus.APPROVED;
            case "REJECT" -> TicketStatus.REJECTED;
            case "ESCALATE" -> TicketStatus.ESCALATED;
            default -> throw new IllegalStateException("Ação de revisão inválida: " + action);
        };
        ticket.review(newStatus, finalResponse);
        Ticket saved = ticketRepository.save(ticket);
        meterRegistry.counter("triage.reviews", "action", action.toUpperCase()).increment();
        log.info("event=ticket_reviewed ticketId={} action={} status={}", ticketId, action, newStatus);
        return saved;
    }

    public Ticket getTicket(String ticketId) {
        return ticketRepository.findById(ticketId)
                .orElseThrow(() -> new java.util.NoSuchElementException("Chamado não encontrado: " + ticketId));
    }
}
