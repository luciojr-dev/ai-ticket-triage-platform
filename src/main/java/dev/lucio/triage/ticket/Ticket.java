package dev.lucio.triage.ticket;

import dev.lucio.triage.domain.Category;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.domain.TicketStatus;

import java.time.Instant;
import java.util.List;

public class Ticket {

    private final String id;
    private final String subject;
    private final String body;
    private final String requesterEmail;
    private final Category category;
    private final Priority priority;
    private TicketStatus status;
    private final double confidence;
    private String suggestedResponse;
    private final List<String> citations;
    private final List<String> guardrailFlags;
    private final boolean needsHumanReview;
    private final Instant createdAt;
    private Instant updatedAt;

    public Ticket(String id, String subject, String body, String requesterEmail,
                  Category category, Priority priority, TicketStatus status, double confidence,
                  String suggestedResponse, List<String> citations, List<String> guardrailFlags,
                  boolean needsHumanReview, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.subject = subject;
        this.body = body;
        this.requesterEmail = requesterEmail;
        this.category = category;
        this.priority = priority;
        this.status = status;
        this.confidence = confidence;
        this.suggestedResponse = suggestedResponse;
        this.citations = citations;
        this.guardrailFlags = guardrailFlags;
        this.needsHumanReview = needsHumanReview;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public void review(TicketStatus newStatus, String finalResponse) {
        this.status = newStatus;
        if (finalResponse != null && !finalResponse.isBlank()) {
            this.suggestedResponse = finalResponse;
        }
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getSubject() { return subject; }
    public String getBody() { return body; }
    public String getRequesterEmail() { return requesterEmail; }
    public Category getCategory() { return category; }
    public Priority getPriority() { return priority; }
    public TicketStatus getStatus() { return status; }
    public double getConfidence() { return confidence; }
    public String getSuggestedResponse() { return suggestedResponse; }
    public List<String> getCitations() { return citations; }
    public List<String> getGuardrailFlags() { return guardrailFlags; }
    public boolean isNeedsHumanReview() { return needsHumanReview; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
