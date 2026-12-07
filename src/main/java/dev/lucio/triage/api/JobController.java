package dev.lucio.triage.api;

import dev.lucio.triage.jobs.InMemoryTriageJobQueue;
import dev.lucio.triage.jobs.TriageJob;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/jobs")
@Tag(name = "Jobs assíncronos")
public class JobController {

    private final InMemoryTriageJobQueue jobQueue;

    public JobController(InMemoryTriageJobQueue jobQueue) {
        this.jobQueue = jobQueue;
    }

    @GetMapping("/{jobId}")
    @Operation(summary = "Consultar status de um job de triagem")
    public TriageJob get(@PathVariable String jobId) {
        return jobQueue.getJob(jobId);
    }

    @GetMapping("/dlq")
    @Operation(summary = "Listar jobs na dead-letter queue")
    public List<TriageJob> deadLetters() {
        return jobQueue.deadLetters();
    }
}
