# Providers de LLM

A interface `LlmProvider` isola o restante do sistema do modelo usado. A seleção é por configuração (`TRIAGE_LLM_PROVIDER`), sem mudança de código.

## mock (padrão)

Provider determinístico baseado em regras de palavras-chave, com resposta montada somente a partir dos trechos recuperados e citações. Serve para rodar, demonstrar e testar o pipeline completo sem chave de API nem custo. Não mede qualidade de LLM.

## openai

Adaptador executável via Chat Completions (`temperature=0`, `response_format=json_object`, limite de tokens de saída), com o mesmo contrato de saída do mock: categoria, prioridade, confiança, resposta sugerida com citações e justificativa. Assunto, chamado e trechos são delimitados como dados não confiáveis no prompt; depois da chamada, o backend verifica se as citações pertencem aos trechos recuperados.

```bash
TRIAGE_LLM_PROVIDER=openai \
OPENAI_API_KEY=<defina-no-ambiente> \
OPENAI_MODEL=gpt-4o-mini \
./mvnw spring-boot:run
```

A chave só é exigida quando este provider é selecionado; a aplicação falha na inicialização se ela estiver ausente.

## bedrock (ponto de extensão)

`BedrockLlmProvider` documenta a integração com AWS Bedrock sem exigir credenciais neste repositório. A implementação de produção:

1. Adiciona a dependência `software.amazon.awssdk:bedrockruntime`.
2. Cria o `BedrockRuntimeClient` com a cadeia padrão de credenciais (IAM role em ECS/EKS/Lambda, variáveis de ambiente ou perfil local) e a região de `AWS_REGION`.
3. Chama `InvokeModel` com `BEDROCK_MODEL_ID` (ex.: modelo Claude no Bedrock), reutilizando o mesmo prompt de sistema e o contrato JSON do provider OpenAI.
4. Faz parse da resposta para `LlmClassification`, mantendo guardrails, confiança calibrada e human-in-the-loop inalterados.

Essa separação é intencional: trocar mock → OpenAI → Bedrock não muda API, RAG, guardrails nem evals — e a avaliação offline (`POST /api/v1/evaluations/run`) permite comparar providers no mesmo dataset antes de promover qualquer mudança.
