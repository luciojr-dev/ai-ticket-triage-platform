# Arquitetura

## Fluxo de triagem

1. `POST /api/v1/tickets/triage` recebe assunto, corpo e e-mail do solicitante (validação Bean Validation).
2. **Guardrails** (`GuardrailService`): mascara CPF/e-mail/telefone e detecta marcadores de prompt injection.
3. **RAG** (`KnowledgeService`): gera embedding da consulta e recupera os top-K trechos.
   - Modo memória: score híbrido = 0,65 × cosseno do embedding local + 0,35 × overlap lexical.
   - Profile `postgres`: distância de cosseno no pgvector (`embedding <=> query`) com índice HNSW.
4. **Classificação** (`LlmProvider`): mock por regras, OpenAI via Chat Completions com JSON estruturado, ou Bedrock (extensão documentada). O prompt exige grounding exclusivo nos trechos e citações `[documentId]`.
5. **Confiança**: `0,55 × confiança do provider + 0,45 × score de recuperação` (com teto em caso de injection).
6. **Human-in-the-loop**: `PENDING_REVIEW` se confiança abaixo do threshold (padrão 0,62), sem contexto recuperado, injection suspeita ou prioridade HIGH/CRITICAL. Caso contrário, `AUTO_SUGGESTED`.
7. Ticket persistido (corpo já sanitizado) e métricas registradas (`triage.total`, `triage.confidence`, `triage.reviews`).

## Ingestão

`POST /api/v1/knowledge/documents` quebra o conteúdo em chunks por parágrafos (máx. ~800 caracteres), com ids citáveis (`id`, `id#2`, ...), gera embeddings e faz upsert. Na primeira execução, a base sintética de `src/main/resources/knowledge/seed-documents.json` é carregada automaticamente.

## Avaliação

`POST /api/v1/evaluations/run` executa o dataset sintético rotulado (`src/main/resources/eval/tickets-eval.json`, 12 casos) pelo mesmo pipeline, sem persistir tickets, e reporta:

- acurácia de categoria e de prioridade;
- precisão e recall do escalonamento para revisão humana;
- cobertura de citações;
- confiança média e o detalhe caso a caso.

Uso pretendido: regressão ao trocar provider/modelo/prompt e calibração do threshold de confiança.

## Observabilidade

- Actuator: `/actuator/health`, `/actuator/metrics`, `/actuator/prometheus`.
- Logs estruturados `key=value` com `requestId` propagado via MDC e header `X-Request-Id`.
- Eventos de domínio logados: `triage_completed`, `ticket_reviewed`, `knowledge_ingested`, `knowledge_seeded`.

## Perfis de execução

| Modo | Storage | LLM | Uso |
|---|---|---|---|
| padrão | memória | mock | demo, testes, CI |
| `postgres` | PostgreSQL + pgvector | mock | persistência e busca vetorial |
| padrão + env | memória | OpenAI | validar provider real |
| `postgres` + env | PostgreSQL + pgvector | OpenAI/Bedrock | cenário próximo de produção |
