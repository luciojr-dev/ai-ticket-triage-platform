package dev.lucio.triage.ai;

import dev.lucio.triage.domain.Category;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.knowledge.RetrievedChunk;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Provider determinístico baseado em regras. Permite rodar, demonstrar e
 * testar o pipeline completo (RAG + guardrails + eval) sem chave de API.
 * A resposta sugerida é montada somente a partir dos trechos recuperados,
 * com citações — o mesmo contrato esperado de um LLM real com grounding.
 */
@Component
@ConditionalOnProperty(name = "triage.llm.provider", havingValue = "mock", matchIfMissing = true)
public class MockLlmProvider implements LlmProvider {

    private static final Map<Category, List<String>> KEYWORDS = Map.of(
            Category.ACCESS, List.of("senha", "login", "acesso", "mfa", "autenticador", "bloqueada", "entrar"),
            Category.BILLING, List.of("fatura", "boleto", "cobranca", "cobrado", "pagamento", "estorno", "cartao"),
            Category.TECHNICAL_INCIDENT, List.of("fora do ar", "erro 500", "lentidao", "indisponivel", "falha", "bug"),
            Category.HOW_TO, List.of("como", "exportar", "convidar", "onde fica", "relatorio"),
            Category.ACCOUNT, List.of("cancelar", "cancelamento", "alterar e-mail", "trocar e-mail", "conta da empresa"));

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public LlmClassification classify(String subject, String sanitizedBody, List<RetrievedChunk> context) {
        String text = normalize(subject + " " + sanitizedBody);

        Map<Category, Integer> scores = new EnumMap<>(Category.class);
        KEYWORDS.forEach((category, words) -> {
            int score = 0;
            for (String word : words) {
                if (text.contains(word)) {
                    score++;
                }
            }
            scores.put(category, score);
        });
        // A categoria do documento mais relevante reforça a classificação.
        if (!context.isEmpty()) {
            scores.merge(context.get(0).category(), 1, Integer::sum);
        }

        Category category = scores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .filter(entry -> entry.getValue() > 0)
                .map(Map.Entry::getKey)
                .orElse(Category.OTHER);

        Priority priority = priorityOf(text, category);
        double confidence = category == Category.OTHER ? 0.35 : Math.min(0.95, 0.55 + 0.12 * scores.get(category));

        String response;
        if (context.isEmpty()) {
            response = "Não encontrei na base de conhecimento informações suficientes para responder com segurança. "
                    + "Um atendente humano vai analisar o chamado.";
        } else {
            RetrievedChunk top = context.get(0);
            response = "Olá! Sobre o seu chamado: " + top.content()
                    + " [" + top.documentId() + "]";
            if (context.size() > 1 && context.get(1).score() > 0.35) {
                response += " Veja também: " + context.get(1).title() + " [" + context.get(1).documentId() + "].";
            }
        }

        return new LlmClassification(category, priority, confidence, response,
                "Classificação por regras determinísticas (provider mock) com grounding nos trechos recuperados.");
    }

    private Priority priorityOf(String text, Category category) {
        if (text.contains("fora do ar") || text.contains("urgente") || text.contains("ninguem consegue")) {
            return Priority.CRITICAL;
        }
        if (text.contains("cobrado duas vezes") || text.contains("duplicada")
                || text.contains("erro 500") || text.contains("perdi o celular")) {
            return Priority.HIGH;
        }
        return switch (category) {
            case ACCESS, BILLING -> Priority.MEDIUM;
            case TECHNICAL_INCIDENT -> Priority.HIGH;
            case ACCOUNT -> text.contains("cancelar") ? Priority.MEDIUM : Priority.LOW;
            default -> Priority.LOW;
        };
    }

    static String normalize(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
    }
}
