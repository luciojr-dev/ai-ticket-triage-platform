package dev.lucio.triage.idempotency;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "triage.storage", havingValue = "memory", matchIfMissing = true)
public class InMemoryIdempotencyStore implements IdempotencyStore {

    private final Map<String, String> responses = new ConcurrentHashMap<>();

    @Override
    public Optional<String> findResponse(String key) {
        return Optional.ofNullable(responses.get(key));
    }

    @Override
    public void saveResponse(String key, String responseJson) {
        responses.putIfAbsent(key, responseJson);
    }
}
