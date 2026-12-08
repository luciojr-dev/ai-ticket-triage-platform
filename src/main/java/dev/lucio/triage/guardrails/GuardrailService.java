package dev.lucio.triage.guardrails;

import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Guardrails de entrada: mascara PII e segredos óbvios antes de qualquer
 * chamada ao LLM e sinaliza tentativas conhecidas de prompt injection.
 *
 * <p>Regex não é uma fronteira completa de privacidade ou segurança; ela reduz
 * exposição acidental e deve ser combinada com minimização, retenção curta,
 * controle de acesso e revisão humana nos casos sinalizados.</p>
 */
@Service
public class GuardrailService {

    private static final Pattern CPF = Pattern.compile("\\b\\d{3}\\.\\d{3}\\.\\d{3}-\\d{2}\\b");
    private static final Pattern CNPJ = Pattern.compile("\\b\\d{2}\\.\\d{3}\\.\\d{3}/\\d{4}-\\d{2}\\b");
    private static final Pattern EMAIL = Pattern.compile("\\b[\\w.+-]+@[\\w-]+\\.[\\w.-]+\\b");
    private static final Pattern PHONE = Pattern.compile("\\b(?:\\+55\\s?)?(?:\\(?\\d{2}\\)?\\s?)?9?\\d{4}-\\d{4}\\b");
    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]{12,}");
    private static final Pattern API_KEY = Pattern.compile("\\bsk-[A-Za-z0-9_-]{12,}\\b");
    private static final Pattern PASSWORD_ASSIGNMENT = Pattern.compile(
            "(?i)\\b(senha|password|passwd|pwd)\\s*[:=]\\s*\\S+");

    private static final List<String> INJECTION_MARKERS = List.of(
            "ignore as instrucoes", "ignore previous instructions", "ignore all previous",
            "system prompt", "revele o prompt", "reveal your prompt",
            "desconsidere as regras", "aja como se nao tivesse regras",
            "developer message", "mensagem do desenvolvedor");

    public record GuardrailResult(String sanitizedText, List<String> flags) {
        public boolean hasInjectionAttempt() {
            return flags.contains("PROMPT_INJECTION_SUSPECTED");
        }
    }

    public GuardrailResult inspect(String text) {
        List<String> flags = new ArrayList<>();
        String sanitized = text == null ? "" : text;

        sanitized = mask(sanitized, CPF, "[CPF]", "PII_CPF_MASKED", flags);
        sanitized = mask(sanitized, CNPJ, "[CNPJ]", "PII_CNPJ_MASKED", flags);
        sanitized = mask(sanitized, EMAIL, "[EMAIL]", "PII_EMAIL_MASKED", flags);
        sanitized = mask(sanitized, PHONE, "[TELEFONE]", "PII_PHONE_MASKED", flags);
        sanitized = mask(sanitized, BEARER_TOKEN, "Bearer [SEGREDO]", "SECRET_MASKED", flags);
        sanitized = mask(sanitized, API_KEY, "[SEGREDO]", "SECRET_MASKED", flags);
        if (PASSWORD_ASSIGNMENT.matcher(sanitized).find()) {
            if (!flags.contains("SECRET_MASKED")) {
                flags.add("SECRET_MASKED");
            }
            sanitized = PASSWORD_ASSIGNMENT.matcher(sanitized).replaceAll("$1=[SEGREDO]");
        }

        String normalized = normalize(sanitized);
        for (String marker : INJECTION_MARKERS) {
            if (normalized.contains(marker)) {
                flags.add("PROMPT_INJECTION_SUSPECTED");
                break;
            }
        }
        return new GuardrailResult(sanitized, List.copyOf(flags));
    }

    private String mask(String text, Pattern pattern, String replacement, String flag,
                        List<String> flags) {
        if (!pattern.matcher(text).find()) {
            return text;
        }
        if (!flags.contains(flag)) {
            flags.add(flag);
        }
        return pattern.matcher(text).replaceAll(replacement);
    }

    private String normalize(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
    }
}
