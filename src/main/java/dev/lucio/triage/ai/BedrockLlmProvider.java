package dev.lucio.triage.ai;

import dev.lucio.triage.config.TriageProperties;
import dev.lucio.triage.knowledge.RetrievedChunk;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Ponto de extensão para AWS Bedrock (TRIAGE_LLM_PROVIDER=bedrock).
 *
 * A implementação de produção usa o AWS SDK for Java v2
 * (software.amazon.awssdk:bedrockruntime) com credenciais da cadeia padrão
 * (IAM role, variáveis de ambiente ou perfil), chamando InvokeModel com o
 * mesmo contrato de prompt/JSON do provider OpenAI. Ver docs/providers.md.
 * Mantido como adaptador explícito para o projeto rodar sem credenciais AWS.
 */
@Component
@ConditionalOnProperty(name = "triage.llm.provider", havingValue = "bedrock")
public class BedrockLlmProvider implements LlmProvider {

    private final TriageProperties properties;

    public BedrockLlmProvider(TriageProperties properties) {
        this.properties = properties;
    }

    @Override
    public String name() {
        return "bedrock";
    }

    @Override
    public LlmClassification classify(String subject, String sanitizedBody, List<RetrievedChunk> context) {
        throw new ProviderUnavailableException(
                "Provider Bedrock é um ponto de extensão documentado em docs/providers.md "
                        + "(region=" + properties.llm().bedrock().region()
                        + ", modelId=" + properties.llm().bedrock().modelId()
                        + "). Use TRIAGE_LLM_PROVIDER=mock ou openai para executar.");
    }
}
