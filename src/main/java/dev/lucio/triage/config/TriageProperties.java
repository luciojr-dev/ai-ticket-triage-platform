package dev.lucio.triage.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "triage")
public record TriageProperties(
        String storage,
        double confidenceThreshold,
        int retrievalTopK,
        Llm llm,
        Jobs jobs,
        RateLimit rateLimit) {

    public TriageProperties {
        if (jobs == null) {
            jobs = new Jobs(200, 2, 3);
        }
        if (rateLimit == null) {
            rateLimit = new RateLimit(30, 5);
        }
    }

    public record Jobs(int queueCapacity, int workers, int maxAttempts) {
    }

    public record RateLimit(double capacity, double refillPerSecond) {
    }

    public record Llm(String provider, OpenAi openai, Bedrock bedrock) {
    }

    public record OpenAi(String apiKey, String model, String baseUrl) {
    }

    public record Bedrock(String region, String modelId) {
    }
}
