package dev.lucio.triage.ai;

/** Falha externa ou de configuração do provider de LLM, sem expor detalhes sensíveis. */
public class ProviderUnavailableException extends RuntimeException {

    public ProviderUnavailableException(String message) {
        super(message);
    }

    public ProviderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
