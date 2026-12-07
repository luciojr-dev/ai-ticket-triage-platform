package dev.lucio.triage.idempotency;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IdempotencyStoreTest {

    @Test
    void firstResponseWins() {
        var store = new InMemoryIdempotencyStore();
        store.saveResponse("key-1", "{\"ticketId\":\"1\"}");
        store.saveResponse("key-1", "{\"ticketId\":\"2\"}");
        assertThat(store.findResponse("key-1")).contains("{\"ticketId\":\"1\"}");
        assertThat(store.findResponse("missing")).isEmpty();
    }
}
