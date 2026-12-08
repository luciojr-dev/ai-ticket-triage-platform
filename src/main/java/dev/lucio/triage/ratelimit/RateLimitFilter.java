package dev.lucio.triage.ratelimit;

import dev.lucio.triage.config.TriageProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rate limiting por IP (token bucket) nas operações da API.
 * Protege provider, ingestão e evals contra abuso. Em produção
 * multi-instância, o bucket deve ir para Redis/API Gateway/WAF.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_BUCKETS = 10_000;
    private static final Duration BUCKET_TTL = Duration.ofMinutes(10);

    private final TriageProperties properties;
    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final TokenBucket overflowBucket;

    public RateLimitFilter(TriageProperties properties) {
        this.properties = properties;
        this.overflowBucket = new TokenBucket(
                properties.rateLimit().capacity(), properties.rateLimit().refillPerSecond());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/v1/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        TokenBucket bucket = bucketFor(request.getRemoteAddr());
        long retryAfter = bucket.tryConsume();
        if (retryAfter > 0) {
            response.setStatus(429);
            response.setContentType("application/problem+json");
            response.setHeader("Retry-After", Long.toString(retryAfter));
            response.getWriter().write(
                    "{\"type\":\"about:blank\",\"title\":\"Muitas requisições\",\"status\":429,"
                            + "\"detail\":\"Limite de requisições excedido; tente novamente em instantes.\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private TokenBucket bucketFor(String client) {
        String key = client == null || client.isBlank() ? "unknown" : client;
        TokenBucket existing = buckets.get(key);
        if (existing != null) {
            return existing;
        }
        if (buckets.size() >= MAX_BUCKETS) {
            cleanupExpired();
        }
        if (buckets.size() >= MAX_BUCKETS) {
            return overflowBucket;
        }
        return buckets.computeIfAbsent(key, ignored -> new TokenBucket(
                properties.rateLimit().capacity(), properties.rateLimit().refillPerSecond()));
    }

    private void cleanupExpired() {
        Instant cutoff = Instant.now().minus(BUCKET_TTL);
        buckets.entrySet().removeIf(entry -> entry.getValue().lastSeen().isBefore(cutoff));
    }

    static class TokenBucket {
        private final double capacity;
        private final double refillPerSecond;
        private double tokens;
        private long lastRefillNanos;
        private volatile Instant lastSeen = Instant.now();

        TokenBucket(double capacity, double refillPerSecond) {
            this.capacity = capacity;
            this.refillPerSecond = refillPerSecond;
            this.tokens = capacity;
            this.lastRefillNanos = System.nanoTime();
        }

        /** Retorna 0 se consumiu; caso contrário, segundos para Retry-After. */
        synchronized long tryConsume() {
            long now = System.nanoTime();
            lastSeen = Instant.now();
            double elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0;
            tokens = Math.min(capacity, tokens + elapsedSeconds * refillPerSecond);
            lastRefillNanos = now;
            if (tokens >= 1) {
                tokens -= 1;
                return 0;
            }
            return Math.max(1, (long) Math.ceil((1 - tokens) / refillPerSecond));
        }

        Instant lastSeen() {
            return lastSeen;
        }
    }
}
