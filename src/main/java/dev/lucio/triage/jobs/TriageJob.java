package dev.lucio.triage.jobs;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Instant;

public class TriageJob {

    public enum Status { QUEUED, PROCESSING, COMPLETED, DLQ }

    private final String id;
    private final String subject;
    private final String body;
    private final String requesterEmail;
    private final Instant createdAt;
    private volatile Status status = Status.QUEUED;
    private volatile int attempts;
    private volatile String ticketId;
    private volatile String lastError;
    private volatile Instant updatedAt;

    public TriageJob(String id, String subject, String body, String requesterEmail) {
        this.id = id;
        this.subject = subject;
        this.body = body;
        this.requesterEmail = requesterEmail;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    void markProcessing() {
        status = Status.PROCESSING;
        attempts++;
        updatedAt = Instant.now();
    }

    void markCompleted(String ticketId) {
        status = Status.COMPLETED;
        this.ticketId = ticketId;
        updatedAt = Instant.now();
    }

    void markFailed(String error, boolean deadLetter) {
        lastError = error == null ? "Falha sem detalhe"
                : error.substring(0, Math.min(error.length(), 500));
        status = deadLetter ? Status.DLQ : Status.QUEUED;
        updatedAt = Instant.now();
    }

    public String getId() { return id; }
    // Conteúdo operacional interno: não serializar na API/DLQ.
    @JsonIgnore public String getSubject() { return subject; }
    @JsonIgnore public String getBody() { return body; }
    @JsonIgnore public String getRequesterEmail() { return requesterEmail; }
    public Status getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public String getTicketId() { return ticketId; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
