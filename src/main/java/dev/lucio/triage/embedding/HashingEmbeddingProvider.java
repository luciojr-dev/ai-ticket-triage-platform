package dev.lucio.triage.embedding;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Embedding local determinístico por feature hashing (384 dimensões).
 * Não substitui um modelo de embeddings real, mas permite rodar e testar
 * o pipeline RAG completo sem chave de API nem custo. Em produção, troque
 * por um provider real (OpenAI, Bedrock Titan etc.) mantendo a interface.
 */
@Component
public class HashingEmbeddingProvider implements EmbeddingProvider {

    public static final int DIMENSIONS = 384;

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    @Override
    public float[] embed(String text) {
        float[] vector = new float[DIMENSIONS];
        if (text == null || text.isBlank()) {
            return vector;
        }
        for (String token : tokenize(text)) {
            int hash = token.hashCode();
            int index = Math.floorMod(hash, DIMENSIONS);
            vector[index] += (hash & 1) == 0 ? 1.0f : -1.0f;
            // Bigrama de caracteres ajuda com variações morfológicas simples.
            if (token.length() > 3) {
                int gramHash = token.substring(0, 3).hashCode();
                vector[Math.floorMod(gramHash, DIMENSIONS)] += 0.5f;
            }
        }
        double norm = 0;
        for (float value : vector) {
            norm += value * value;
        }
        norm = Math.sqrt(norm);
        if (norm > 0) {
            for (int i = 0; i < vector.length; i++) {
                vector[i] = (float) (vector[i] / norm);
            }
        }
        return vector;
    }

    public static java.util.List<String> tokenize(String text) {
        String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return java.util.Arrays.stream(normalized.split("[^a-z0-9]+"))
                .filter(token -> token.length() > 2)
                .toList();
    }

    public static double cosine(float[] a, float[] b) {
        double dot = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            dot += a[i] * b[i];
        }
        return dot;
    }
}
