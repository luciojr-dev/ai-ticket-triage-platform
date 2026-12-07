package dev.lucio.triage.embedding;

/** Gera vetores para busca semântica. Implementações podem ser locais ou via API. */
public interface EmbeddingProvider {

    int dimensions();

    float[] embed(String text);
}
