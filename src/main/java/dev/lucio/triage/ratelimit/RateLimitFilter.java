package dev.lucio.triage.ratelimit;

import dev.lucio.triage.config.TriageProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rate limiting por IP (token bucket) nos endpoints de triagem.
 * Protege o provider de LLM (custo/latência) contra abuso e retries em massa.
 * Em produção multi-instância, o bucket vai para Redis/API Gateway.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final TriageProperties properties;
    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    public RateLimitFilter(TriageProperties properties) {
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/v1/tickets/triage");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String client = request.getRemoteAddr();
        TokenBucket bucket = buckets.computeIfAbsent(client, key -> new TokenBucket(
                properties.rateLimit().capacity(), properties.rateLimit().refillPerSecond()));
        if (!bucket.tryConsume()) {
            response.setStatus(429);
            response.setContentType("application/problem+json");
            response.setHeader("Retry-After", "1");
            response.getWriter().write(
                    "{\"type\":\"about:blank\",\"title\":\"Muitas requisições\",\"status\":429,"
                            + "\"detail\":\"Limite de requisições excedido; tente novamente em instantes.\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    static class TokenBucket {
        private final double capacity;
        private final double refillPerSecond;
        private double tokens;
        private long lastRefillNanos;

        TokenBucket(double capacity, double refillPerSecond) {
            this.capacity = capacity;
            this.refillPerSecond = refillPerSecond;
            this.tokens = capacity;
            this.lastRefillNanos = System.nanoTime();
        }

        synchronized boolean tryConsume() {
            long now = System.nanoTime();
            double elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0;
            tokens = Math.min(capacity, tokens + elapsedSeconds * refillPerSecond);
            lastRefillNanos = now;
            if (tokens >= 1) {
                tokens -= 1;
                return true;
            }
            return false;
        }
    }
}
