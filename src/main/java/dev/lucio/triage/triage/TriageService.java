package dev.lucio.triage.triage;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.lucio.triage.ai.LlmProvider;
import dev.lucio.triage.ai.ProviderUnavailableException;
import dev.lucio.triage.config.TriageProperties;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.domain.TicketStatus;
import dev.lucio.triage.guardrails.GuardrailService;
import dev.lucio.triage.idempotency.IdempotencyStore;
import dev.lucio.triage.knowledge.KnowledgeService;
import dev.lucio.triage.knowledge.RetrievedChunk;
import dev.lucio.triage.ticket.Ticket;
import dev.lucio.triage.ticket.TicketRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Pipeline de triagem: guardrails -> RAG -> classificação (LLM) ->
 * verificação de grounding/citações -> confiança -> human-in-the-loop.
 */
@Service
public class TriageService {

    private static final Logger log = LoggerFactory.getLogger(TriageService.class);
    private static final Pattern CITATION = Pattern.compile("\\[([A-Za-z0-9._-]+(?:#\\d+)?)]");

    private final GuardrailService guardrails;
    private final KnowledgeService knowledgeService;
    private final LlmProvider llmProvider;
    private final TicketRepository ticketRepository;
    private final TriageProperties properties;
    private final MeterRegistry meterRegistry;
    private final IdempotencyStore idempotencyStore;
    private final ObjectMapper objectMapper;
    private final Object[] idempotencyStripes = new Object[64];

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
        for (int i = 0; i < idempotencyStripes.length; i++) {
            idempotencyStripes[i] = new Object();
        }
    }

    /**
     * Triagem idempotente. A chave é armazenada como hash; locks por faixa
     * evitam duplicação concorrente na mesma instância. Em múltiplas
     * instâncias, a garantia forte exige claim transacional no banco/Redis.
     */
    public TriageResult triageIdempotent(String idempotencyKey, String subject, String body,
                                         String requesterEmail) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return triage(subject, body, requesterEmail);
        }
        String hashedKey = sha256(idempotencyKey.trim());
        Object stripe = idempotencyStripes[Math.floorMod(hashedKey.hashCode(), idempotencyStripes.length)];
        synchronized (stripe) {
            var existing = idempotencyStore.findResponse(hashedKey);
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
                idempotencyStore.saveResponse(hashedKey, objectMapper.writeValueAsString(result));
            } catch (Exception ex) {
                log.warn("event=idempotency_save_failed errorType={}", ex.getClass().getSimpleName());
            }
            return result;
        }
    }

    public TriageResult triage(String subject, String body, String requesterEmail) {
        return triage(subject, body, requesterEmail, true);
    }

    public TriageResult triage(String subject, String body, String requesterEmail, boolean persist) {
        GuardrailService.GuardrailResult subjectGuard = guardrails.inspect(subject);
        GuardrailService.GuardrailResult bodyGuard = guardrails.inspect(body);
        List<String> flags = new ArrayList<>(subjectGuard.flags());
        bodyGuard.flags().forEach(flag -> {
            if (!flags.contains(flag)) {
                flags.add(flag);
            }
        });

        String query = subjectGuard.sanitizedText() + " " + bodyGuard.sanitizedText();
        List<RetrievedChunk> chunks = knowledgeService.search(query, properties.retrievalTopK());
        LlmProvider.LlmClassification classification = classify(
                subjectGuard.sanitizedText(), bodyGuard.sanitizedText(), chunks);

        String rawResponse = classification.suggestedResponse() == null
                ? "" : classification.suggestedResponse().trim();
        GuardrailService.GuardrailResult outputGuard = guardrails.inspect(rawResponse);
        String suggestedResponse = outputGuard.sanitizedText();
        if (!outputGuard.flags().isEmpty() && !flags.contains("OUTPUT_PII_OR_SECRET_MASKED")) {
            flags.add("OUTPUT_PII_OR_SECRET_MASKED");
        }

        Set<String> retrievedIds = chunks.stream()
                .map(RetrievedChunk::documentId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> citedIds = extractCitations(suggestedResponse);
        List<String> verifiedCitations = citedIds.stream()
                .filter(retrievedIds::contains)
                .toList();
        boolean unknownCitation = citedIds.stream().anyMatch(id -> !retrievedIds.contains(id));
        boolean citationMissing = !chunks.isEmpty() && verifiedCitations.isEmpty();
        boolean emptyResponse = suggestedResponse.isBlank();
        if (citationMissing) {
            flags.add("CITATION_MISSING");
        }
        if (unknownCitation) {
            flags.add("CITATION_UNKNOWN");
        }
        if (emptyResponse) {
            flags.add("PROVIDER_EMPTY_RESPONSE");
            suggestedResponse = "Não foi possível gerar uma sugestão segura. "
                    + "Um atendente humano vai analisar o chamado.";
        }

        double providerConfidence = clamp(classification.confidence());
        double topScore = chunks.isEmpty() ? 0 : clamp(chunks.get(0).score());
        double confidence = 0.55 * providerConfidence + 0.45 * topScore;
        if (flags.contains("PROMPT_INJECTION_SUSPECTED")) {
            confidence = Math.min(confidence, 0.30);
        }
        if (citationMissing || unknownCitation || emptyResponse) {
            confidence = Math.min(confidence, 0.45);
        }
        confidence = Math.round(clamp(confidence) * 100.0) / 100.0;

        boolean needsHumanReview = confidence < properties.confidenceThreshold()
                || chunks.isEmpty()
                || citationMissing
                || unknownCitation
                || emptyResponse
                || flags.contains("PROMPT_INJECTION_SUSPECTED")
                || classification.priority() == Priority.CRITICAL
                || classification.priority() == Priority.HIGH;

        TicketStatus status = needsHumanReview ? TicketStatus.PENDING_REVIEW : TicketStatus.AUTO_SUGGESTED;
        String ticketId = UUID.randomUUID().toString();
        Instant now = Instant.now();

        if (persist) {
            ticketRepository.save(new Ticket(
                    ticketId, subjectGuard.sanitizedText(), bodyGuard.sanitizedText(), requesterEmail,
                    classification.category(), classification.priority(), status, confidence,
                    suggestedResponse, verifiedCitations, flags, needsHumanReview, now, now));
        }

        meterRegistry.counter("triage.total",
                "category", classification.category().name(),
                "status", status.name(),
                "provider", llmProvider.name()).increment();
        meterRegistry.summary("triage.confidence").record(confidence);
        meterRegistry.summary("triage.retrieval.top_score").record(topScore);
        if (citationMissing || unknownCitation) {
            meterRegistry.counter("triage.citation_issues",
                    "type", unknownCitation ? "unknown" : "missing").increment();
        }
        log.info("event=triage_completed ticketId={} category={} priority={} confidence={} "
                        + "needsHumanReview={} provider={} citations={} flags={}",
                ticketId, classification.category(), classification.priority(), confidence,
                needsHumanReview, llmProvider.name(), verifiedCitations.size(), flags);

        return new TriageResult(ticketId, classification.category(), classification.priority(), status,
                confidence, suggestedResponse, verifiedCitations, chunks, List.copyOf(flags),
                needsHumanReview, llmProvider.name(), classification.rationale());
    }

    public Ticket review(String ticketId, String action, String finalResponse,
                         String reviewer, String notes) {
        Ticket ticket = getTicket(ticketId);
        if (ticket.getStatus() == TicketStatus.APPROVED
                || ticket.getStatus() == TicketStatus.REJECTED
                || ticket.getStatus() == TicketStatus.ESCALATED) {
            throw new IllegalStateException(
                    "Chamado já revisado e em estado terminal: " + ticket.getStatus());
        }
        String normalizedAction = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        TicketStatus newStatus = switch (normalizedAction) {
            case "APPROVE" -> TicketStatus.APPROVED;
            case "REJECT" -> TicketStatus.REJECTED;
            case "ESCALATE" -> TicketStatus.ESCALATED;
            default -> throw new IllegalArgumentException("Ação de revisão inválida: " + action);
        };
        ticket.review(newStatus, finalResponse, reviewer, notes);
        Ticket saved = ticketRepository.save(ticket);
        meterRegistry.counter("triage.reviews", "action", normalizedAction).increment();
        log.info("event=ticket_reviewed ticketId={} action={} status={} reviewerPresent={}",
                ticketId, normalizedAction, newStatus, reviewer != null && !reviewer.isBlank());
        return saved;
    }

    public Ticket getTicket(String ticketId) {
        return ticketRepository.findById(ticketId)
                .orElseThrow(() -> new NoSuchElementException("Chamado não encontrado: " + ticketId));
    }

    private LlmProvider.LlmClassification classify(String subject, String body,
                                                   List<RetrievedChunk> chunks) {
        Timer.Sample sample = Timer.start(meterRegistry);
        String outcome = "success";
        try {
            LlmProvider.LlmClassification classification = llmProvider.classify(subject, body, chunks);
            if (classification == null || classification.category() == null
                    || classification.priority() == null) {
                throw new ProviderUnavailableException("Provider de LLM retornou classificação incompleta");
            }
            return classification;
        } catch (ProviderUnavailableException ex) {
            outcome = "failure";
            meterRegistry.counter("triage.provider.failures", "provider", llmProvider.name()).increment();
            throw ex;
        } catch (RuntimeException ex) {
            outcome = "failure";
            meterRegistry.counter("triage.provider.failures", "provider", llmProvider.name()).increment();
            throw new ProviderUnavailableException(
                    "Provider de LLM indisponível ou retornou resposta inválida", ex);
        } finally {
            sample.stop(meterRegistry.timer("triage.provider.latency",
                    "provider", llmProvider.name(), "outcome", outcome));
        }
    }

    private Set<String> extractCitations(String response) {
        Set<String> citations = new LinkedHashSet<>();
        Matcher matcher = CITATION.matcher(response);
        while (matcher.find()) {
            citations.add(matcher.group(1));
        }
        return citations;
    }

    private double clamp(double value) {
        if (Double.isNaN(value)) {
            return 0;
        }
        return Math.max(0, Math.min(1, value));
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
