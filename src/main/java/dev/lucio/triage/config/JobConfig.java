package dev.lucio.triage.config;

import dev.lucio.triage.jobs.TriageJobProcessor;
import dev.lucio.triage.triage.TriageService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JobConfig {

    @Bean
    TriageJobProcessor triageJobProcessor(TriageService triageService) {
        return job -> triageService.triage(job.getSubject(), job.getBody(), job.getRequesterEmail());
    }
}
