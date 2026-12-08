package dev.lucio.triage.security;

import dev.lucio.triage.config.TriageProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Autenticação de serviço por API key, separada em papéis de operador e admin.
 *
 * <p>É uma proteção proporcional para uma API interna/de demonstração controlada.
 * Um produto multiusuário voltado ao cliente final deve evoluir para OAuth2/OIDC,
 * identidade por usuário/tenant e autorização por recurso.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyAuthFilter.class);

    private final TriageProperties.Security security;

    public ApiKeyAuthFilter(TriageProperties properties) {
        this.security = properties.security();
        if (security.requireApiKey() && !security.enabled()) {
            throw new IllegalStateException(
                    "TRIAGE_REQUIRE_API_KEY=true exige TRIAGE_OPERATOR_API_KEY ou TRIAGE_ADMIN_API_KEY");
        }
        if (!security.enabled()) {
            log.warn("event=api_key_auth_disabled detail=uso_restrito_a_demonstracao_local");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "/actuator/health".equals(path) || path.startsWith("/actuator/health/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!security.enabled()) {
            filterChain.doFilter(request, response);
            return;
        }

        String presented = request.getHeader("X-API-Key");
        boolean admin = matches(presented, security.adminApiKey());
        boolean operator = admin || matches(presented, security.operatorApiKey());

        if (!operator) {
            reject(response, 401, "Autenticação necessária",
                    "Informe uma chave válida no header X-API-Key.");
            return;
        }
        if (requiresAdmin(request) && !admin) {
            reject(response, 403, "Permissão insuficiente",
                    "Esta operação exige a chave de administrador.");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean requiresAdmin(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        return ("POST".equals(method) && "/api/v1/knowledge/documents".equals(path))
                || ("POST".equals(method) && "/api/v1/evaluations/run".equals(path))
                || ("GET".equals(method) && "/api/v1/jobs/dlq".equals(path))
                || path.startsWith("/actuator/")
                || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs");
    }

    private boolean matches(String presented, String expected) {
        if (presented == null || presented.isBlank() || expected == null || expected.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                presented.trim().getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    private void reject(HttpServletResponse response, int status, String title, String detail)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(
                "{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                        + ",\"detail\":\"" + detail + "\"}");
    }
}
