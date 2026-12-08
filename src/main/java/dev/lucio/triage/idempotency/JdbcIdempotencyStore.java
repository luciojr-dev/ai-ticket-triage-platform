package dev.lucio.triage.idempotency;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "triage.storage", havingValue = "postgres")
public class JdbcIdempotencyStore implements IdempotencyStore {

    private final JdbcTemplate jdbcTemplate;

    public JdbcIdempotencyStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<String> findResponse(String key) {
        List<String> result = jdbcTemplate.query("""
                SELECT response_json FROM idempotency_keys
                WHERE key = ? AND created_at >= now() - interval '24 hours'
                """, (rs, rowNum) -> rs.getString(1), key);
        return result.stream().findFirst();
    }

    @Override
    public void saveResponse(String key, String responseJson) {
        jdbcTemplate.update("""
                INSERT INTO idempotency_keys (key, response_json, created_at)
                VALUES (?, ?, now())
                ON CONFLICT (key) DO UPDATE
                    SET response_json = EXCLUDED.response_json,
                        created_at = EXCLUDED.created_at
                    WHERE idempotency_keys.created_at < now() - interval '24 hours'
                """, key, responseJson);
    }
}
