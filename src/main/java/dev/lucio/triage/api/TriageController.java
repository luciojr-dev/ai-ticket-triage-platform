package dev.lucio.triage.api;

import dev.lucio.triage.jobs.InMemoryTriageJobQueue;
import dev.lucio.triage.jobs.TriageJob;
import dev.lucio.triage.ticket.Ticket;
import dev.lucio.triage.triage.TriageResult;
import dev.lucio.triage.triage.TriageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/tickets")
@Tag(name = "Triagem de chamados")
public class TriageController {

    private final TriageService triageService;
    private final InMemoryTriageJobQueue jobQueue;

    public TriageController(TriageService triageService, InMemoryTriageJobQueue jobQueue) {
        this.triageService = triageService;
        this.jobQueue = jobQueue;
    }

    public record TriageRequest(
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 5000) String body,
            @Email @Size(max = 254) String requesterEmail) {
    }

    public record ReviewRequest(
            @NotBlank @Pattern(regexp = "(?i)APPROVE|REJECT|ESCALATE") String action,
            @NotBlank @Size(max = 100) String reviewer,
            @Size(max = 5000) String finalResponse,
            @Size(max = 1000) String notes) {
    }

    @PostMapping("/triage")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Triar um chamado com RAG, guardrails e human-in-the-loop")
    public TriageResult triage(@Valid @RequestBody TriageRequest request,
                               @RequestHeader(value = "Idempotency-Key", required = false)
                               @Size(max = 128) @Pattern(regexp = "[A-Za-z0-9._:-]+") String idempotencyKey) {
        return triageService.triageIdempotent(idempotencyKey, request.subject(), request.body(),
                request.requesterEmail());
    }

    @PostMapping("/triage/async")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Enfileirar triagem assíncrona (retry + DLQ); consulte GET /api/v1/jobs/{id}")
    public TriageJob triageAsync(@Valid @RequestBody TriageRequest request) {
        return jobQueue.enqueue(request.subject(), request.body(), request.requesterEmail());
    }

    @GetMapping("/{ticketId}")
    @Operation(summary = "Consultar um chamado triado")
    public Ticket get(@PathVariable String ticketId) {
        return triageService.getTicket(ticketId);
    }

    @PostMapping("/{ticketId}/review")
    @Operation(summary = "Revisão humana: APPROVE, REJECT ou ESCALATE")
    public Ticket review(@PathVariable String ticketId, @Valid @RequestBody ReviewRequest request) {
        return triageService.review(ticketId, request.action(), request.finalResponse(),
                request.reviewer(), request.notes());
    }
}
