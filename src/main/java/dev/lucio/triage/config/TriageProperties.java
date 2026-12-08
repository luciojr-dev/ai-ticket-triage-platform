package dev.lucio.triage.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "triage")
public record TriageProperties(
        String storage,
        double confidenceThreshold,
        int retrievalTopK,
        Llm llm,
        Jobs jobs,
        RateLimit rateLimit,
        Security security) {

    public TriageProperties {
        if (storage == null || storage.isBlank()) {
            storage = "memory";
        }
        if (confidenceThreshold < 0 || confidenceThreshold > 1) {
            throw new IllegalArgumentException("triage.confidence-threshold deve estar entre 0 e 1");
        }
        if (retrievalTopK < 1 || retrievalTopK > 20) {
            throw new IllegalArgumentException("triage.retrieval-top-k deve estar entre 1 e 20");
        }
        if (jobs == null) {
            jobs = new Jobs(200, 2, 3);
        }
        if (jobs.queueCapacity() < 1 || jobs.workers() < 1 || jobs.maxAttempts() < 1) {
            throw new IllegalArgumentException("configuração de jobs deve usar valores positivos");
        }
        if (rateLimit == null) {
            rateLimit = new RateLimit(30, 5);
        }
        if (rateLimit.capacity() < 1 || rateLimit.refillPerSecond() <= 0) {
            throw new IllegalArgumentException("configuração de rate limit deve usar valores positivos");
        }
        if (security == null) {
            security = new Security(false, "", "");
        }
    }

    public record Jobs(int queueCapacity, int workers, int maxAttempts) {
    }

    public record RateLimit(double capacity, double refillPerSecond) {
    }

    /**
     * Chaves de API separadas por papel. O modo sem chaves existe apenas para
     * demonstração local; fora dela, defina requireApiKey=true e forneça as
     * chaves por variáveis de ambiente/secret manager.
     */
    public record Security(boolean requireApiKey, String operatorApiKey, String adminApiKey) {
        public Security {
            operatorApiKey = operatorApiKey == null ? "" : operatorApiKey.trim();
            adminApiKey = adminApiKey == null ? "" : adminApiKey.trim();
        }

        public boolean enabled() {
            return !operatorApiKey.isBlank() || !adminApiKey.isBlank();
        }
    }

    public record Llm(String provider, OpenAi openai, Bedrock bedrock) {
    }

    public record OpenAi(String apiKey, String model, String baseUrl) {
    }

    public record Bedrock(String region, String modelId) {
    }
}
