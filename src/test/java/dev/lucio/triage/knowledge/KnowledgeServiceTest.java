package dev.lucio.triage.knowledge;

import dev.lucio.triage.domain.Category;
import dev.lucio.triage.embedding.HashingEmbeddingProvider;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeServiceTest {

    private final KnowledgeService service = new KnowledgeService(
            new InMemoryKnowledgeRepository(), new HashingEmbeddingProvider());

    @Test
    void searchFindsRelevantDocument() {
        service.ingest(new KnowledgeDocument("kb-senha", "Redefinição de senha",
                "Para redefinir a senha, clique em esqueci minha senha na tela de login.",
                "teste", Category.ACCESS));
        service.ingest(new KnowledgeDocument("kb-fatura", "Segunda via de fatura",
                "A segunda via do boleto fica em Financeiro > Faturas.",
                "teste", Category.BILLING));

        var results = service.search("esqueci minha senha, como redefino?", 2);

        assertThat(results).isNotEmpty();
        assertThat(results.get(0).documentId()).isEqualTo("kb-senha");
        assertThat(results.get(0).score()).isGreaterThan(0);
    }

    @Test
    void chunkingSplitsLongContent() {
        String paragraph = "a".repeat(500);
        var chunks = KnowledgeService.chunk(paragraph + "\n\n" + paragraph + "\n\n" + paragraph);
        assertThat(chunks).hasSizeGreaterThan(1);
    }
}
