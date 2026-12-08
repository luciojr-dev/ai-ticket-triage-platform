package dev.lucio.triage.idempotency;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "triage.storage", havingValue = "memory", matchIfMissing = true)
public class InMemoryIdempotencyStore implements IdempotencyStore {

    private static final Duration TTL = Duration.ofHours(24);
    private static final int MAX_ENTRIES = 10_000;

    private record Entry(String responseJson, Instant createdAt) {
    }

    private final Map<String, Entry> responses = new ConcurrentHashMap<>();

    @Override
    public Optional<String> findResponse(String key) {
        Entry entry = responses.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.createdAt().plus(TTL).isBefore(Instant.now())) {
            responses.remove(key, entry);
            return Optional.empty();
        }
        return Optional.of(entry.responseJson());
    }

    @Override
    public void saveResponse(String key, String responseJson) {
        if (responses.size() >= MAX_ENTRIES) {
            Instant cutoff = Instant.now().minus(TTL);
            responses.entrySet().removeIf(entry -> entry.getValue().createdAt().isBefore(cutoff));
        }
        if (responses.size() < MAX_ENTRIES) {
            responses.putIfAbsent(key, new Entry(responseJson, Instant.now()));
        }
    }
}
