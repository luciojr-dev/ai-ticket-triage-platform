package dev.lucio.triage.idempotency;

import java.util.Optional;

/**
 * Armazena a resposta de requisições com Idempotency-Key para que retries
 * do cliente (timeout, rede) não criem chamados duplicados.
 */
public interface IdempotencyStore {

    Optional<String> findResponse(String key);

    void saveResponse(String key, String responseJson);
}
