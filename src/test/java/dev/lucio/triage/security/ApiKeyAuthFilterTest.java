package dev.lucio.triage.security;

import dev.lucio.triage.config.TriageProperties;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiKeyAuthFilterTest {

    private TriageProperties properties(boolean require, String operator, String admin) {
        return new TriageProperties("memory", 0.62, 4,
                new TriageProperties.Llm("mock",
                        new TriageProperties.OpenAi("", "model", "https://api.openai.com/v1"),
                        new TriageProperties.Bedrock("us-east-1", "model")),
                new TriageProperties.Jobs(200, 2, 3),
                new TriageProperties.RateLimit(30, 5),
                new TriageProperties.Security(require, operator, admin));
    }

    @Test
    void operatorCannotIngestKnowledge() throws Exception {
        var filter = new ApiKeyAuthFilter(properties(true, "operator-key", "admin-key"));
        var request = new MockHttpServletRequest("POST", "/api/v1/knowledge/documents");
        request.addHeader("X-API-Key", "operator-key");
        var response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> called.set(true));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(called).isFalse();
    }

    @Test
    void adminCanRunEvaluation() throws Exception {
        var filter = new ApiKeyAuthFilter(properties(true, "operator-key", "admin-key"));
        var request = new MockHttpServletRequest("POST", "/api/v1/evaluations/run");
        request.addHeader("X-API-Key", "admin-key");
        var response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> called.set(true));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(called).isTrue();
    }

    @Test
    void missingKeyIsRejectedWhenAuthEnabled() throws Exception {
        var filter = new ApiKeyAuthFilter(properties(true, "operator-key", "admin-key"));
        var request = new MockHttpServletRequest("POST", "/api/v1/tickets/triage");
        var response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            throw new AssertionError("chain não deveria ser chamada");
        };

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void requiredAuthWithoutKeysFailsFast() {
        assertThatThrownBy(() -> new ApiKeyAuthFilter(properties(true, "", "")))
                .isInstanceOf(IllegalStateException.class);
    }
}
