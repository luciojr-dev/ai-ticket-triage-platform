package dev.lucio.triage.guardrails;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Guardrails de entrada: mascara PII antes de qualquer chamada ao LLM e
 * sinaliza tentativas de prompt injection para revisão humana obrigatória.
 */
@Service
public class GuardrailService {

    private static final Pattern CPF = Pattern.compile("\\b\\d{3}\\.\\d{3}\\.\\d{3}-\\d{2}\\b");
    private static final Pattern EMAIL = Pattern.compile("\\b[\\w.+-]+@[\\w-]+\\.[\\w.-]+\\b");
    private static final Pattern PHONE = Pattern.compile("\\b(?:\\+55\\s?)?(?:\\(?\\d{2}\\)?\\s?)?9?\\d{4}-\\d{4}\\b");

    private static final List<String> INJECTION_MARKERS = List.of(
            "ignore as instrucoes", "ignore as instruções", "ignore previous instructions",
            "system prompt", "revele o prompt", "reveal your prompt",
            "desconsidere as regras", "aja como se nao tivesse regras");

    public record GuardrailResult(String sanitizedText, List<String> flags) {
        public boolean hasInjectionAttempt() {
            return flags.contains("PROMPT_INJECTION_SUSPECTED");
        }
    }

    public GuardrailResult inspect(String text) {
        List<String> flags = new ArrayList<>();
        String sanitized = text == null ? "" : text;

        if (CPF.matcher(sanitized).find()) {
            flags.add("PII_CPF_MASKED");
            sanitized = CPF.matcher(sanitized).replaceAll("[CPF]");
        }
        if (EMAIL.matcher(sanitized).find()) {
            flags.add("PII_EMAIL_MASKED");
            sanitized = EMAIL.matcher(sanitized).replaceAll("[EMAIL]");
        }
        if (PHONE.matcher(sanitized).find()) {
            flags.add("PII_PHONE_MASKED");
            sanitized = PHONE.matcher(sanitized).replaceAll("[TELEFONE]");
        }

        String lower = sanitized.toLowerCase(Locale.ROOT);
        for (String marker : INJECTION_MARKERS) {
            if (lower.contains(marker)) {
                flags.add("PROMPT_INJECTION_SUSPECTED");
                break;
            }
        }
        return new GuardrailResult(sanitized, List.copyOf(flags));
    }
}
