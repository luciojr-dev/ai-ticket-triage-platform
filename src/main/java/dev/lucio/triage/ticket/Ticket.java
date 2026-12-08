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
    private String reviewedBy;
    private String reviewNotes;
    private Instant reviewedAt;

    public Ticket(String id, String subject, String body, String requesterEmail,
                  Category category, Priority priority, TicketStatus status, double confidence,
                  String suggestedResponse, List<String> citations, List<String> guardrailFlags,
                  boolean needsHumanReview, Instant createdAt, Instant updatedAt) {
        this(id, subject, body, requesterEmail, category, priority, status, confidence,
                suggestedResponse, citations, guardrailFlags, needsHumanReview,
                createdAt, updatedAt, null, null, null);
    }

    public Ticket(String id, String subject, String body, String requesterEmail,
                  Category category, Priority priority, TicketStatus status, double confidence,
                  String suggestedResponse, List<String> citations, List<String> guardrailFlags,
                  boolean needsHumanReview, Instant createdAt, Instant updatedAt,
                  String reviewedBy, String reviewNotes, Instant reviewedAt) {
        this.id = id;
        this.subject = subject;
        this.body = body;
        this.requesterEmail = requesterEmail;
        this.category = category;
        this.priority = priority;
        this.status = status;
        this.confidence = confidence;
        this.suggestedResponse = suggestedResponse;
        this.citations = citations == null ? List.of() : List.copyOf(citations);
        this.guardrailFlags = guardrailFlags == null ? List.of() : List.copyOf(guardrailFlags);
        this.needsHumanReview = needsHumanReview;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.reviewedBy = reviewedBy;
        this.reviewNotes = reviewNotes;
        this.reviewedAt = reviewedAt;
    }

    public void review(TicketStatus newStatus, String finalResponse, String reviewer, String notes) {
        this.status = newStatus;
        if (finalResponse != null && !finalResponse.isBlank()) {
            this.suggestedResponse = finalResponse.trim();
        }
        this.reviewedBy = reviewer == null ? null : reviewer.trim();
        this.reviewNotes = notes == null || notes.isBlank() ? null : notes.trim();
        this.reviewedAt = Instant.now();
        this.updatedAt = this.reviewedAt;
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
    public String getReviewedBy() { return reviewedBy; }
    public String getReviewNotes() { return reviewNotes; }
    public Instant getReviewedAt() { return reviewedAt; }
}
