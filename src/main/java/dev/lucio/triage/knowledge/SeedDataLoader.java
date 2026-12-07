package dev.lucio.triage.knowledge;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.List;

/** Carrega a base de conhecimento sintética de exemplo na primeira execução. */
@Component
public class SeedDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedDataLoader.class);

    private final KnowledgeService knowledgeService;
    private final ObjectMapper objectMapper;

    public SeedDataLoader(KnowledgeService knowledgeService, ObjectMapper objectMapper) {
        this.knowledgeService = knowledgeService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (knowledgeService.count() > 0) {
            return;
        }
        try (InputStream input = new ClassPathResource("knowledge/seed-documents.json").getInputStream()) {
            List<KnowledgeDocument> documents = objectMapper.readValue(input, new TypeReference<>() {
            });
            documents.forEach(knowledgeService::ingest);
            log.info("event=knowledge_seeded documents={}", documents.size());
        }
    }
}
