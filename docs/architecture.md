# Arquitetura

## Fluxo de triagem

1. A requisição passa por `X-Request-Id` validado, autenticação por API key quando configurada e rate limiting por IP.
2. `POST /api/v1/tickets/triage` recebe assunto, corpo e e-mail opcional do solicitante, com validação de tamanho/formato.
3. **Guardrails de entrada** mascaram padrões conhecidos de CPF, CNPJ, e-mail, telefone e segredos óbvios; marcadores de prompt injection são sinalizados.
4. **RAG** recupera candidatos e aplica reranking leve por diversidade documental.
   - Memória: `0,65 × cosseno do embedding local + 0,35 × overlap lexical`.
   - PostgreSQL: `0,65 × pgvector/HNSW + 0,35 × full-text em português`, com limiar mínimo.
5. **Provider de LLM**: mock determinístico por padrão ou adaptador OpenAI executável. Bedrock é apenas ponto de extensão documentado.
6. **Grounding**: a resposta passa por guardrails de saída e só citações `[documentId]` presentes nos trechos recuperados são consideradas verificadas. Citação ausente/desconhecida ou resposta vazia força revisão humana.
7. **Confiança**: `0,55 × confiança do provider + 0,45 × score do melhor trecho`, com tetos para injection e problemas de citação. É uma regra explicável, não calibração estatística.
8. **Human-in-the-loop**: `PENDING_REVIEW` para baixa confiança, sem contexto, injection, problema de citação ou prioridade HIGH/CRITICAL. Caso contrário, `AUTO_SUGGESTED`.
9. Assunto e corpo persistidos já estão sanitizados. A revisão registra ação, revisor, notas e timestamp; estados terminais não podem ser revisados novamente.

## Autenticação e papéis

- Sem chaves configuradas: modo de demonstração local, com aviso no log.
- `TRIAGE_REQUIRE_API_KEY=true`: a aplicação não inicia sem ao menos uma chave.
- Chave de operador: triagem, consulta de ticket/job, revisão e busca na base.
- Chave admin: operador + ingestão, evals, DLQ, Actuator detalhado e Swagger/OpenAPI.
- `/actuator/health` permanece público para healthcheck.

API key é adequada para serviço interno/demo controlada. Produto multiusuário exige OAuth2/OIDC, identidade por usuário/tenant e autorização por recurso.

## Ingestão e conhecimento

`POST /api/v1/knowledge/documents` divide o conteúdo em chunks de até 800 caracteres, inclusive parágrafos longos sem quebras. Reingerir um documento remove primeiro todos os chunks anteriores, evitando fontes obsoletas citáveis. A base sintética inicial é carregada apenas quando o repositório está vazio.

## Processamento assíncrono e idempotência

- Fila em memória com capacidade limitada, workers, retry com backoff e DLQ.
- Jobs não expõem assunto, corpo ou e-mail na serialização da API.
- `Idempotency-Key` é validada, armazenada como hash e expira em 24 horas.
- Locks por faixa evitam duplicação concorrente na mesma instância; múltiplas instâncias ainda exigem claim transacional.

## Avaliação

`POST /api/v1/evaluations/run` executa 12 casos sintéticos rotulados sem persistir tickets e reporta acurácia de categoria/prioridade, precisão/recall de escalonamento, cobertura de citações verificadas, confiança média, taxa de revisão humana e score médio do melhor trecho.

O dataset mede regressão do pipeline; não prova qualidade em operação real.

## Observabilidade

- Actuator: health público; metrics/Prometheus protegidos quando há chave admin.
- Logs `key=value` com `requestId`, sem registrar corpo do chamado ou chaves.
- Métricas de triagem, confiança, retrieval, citações, revisões, jobs/DLQ, latência e falhas do provider.

## Perfis de execução

| Modo | Storage | LLM | Uso |
|---|---|---|---|
| padrão | memória | mock | demo local, testes, CI |
| `postgres` | PostgreSQL + pgvector | mock | persistência e busca híbrida |
| padrão + env | memória | OpenAI | validar provider real |
| `postgres` + env | PostgreSQL + pgvector | OpenAI | cenário próximo de produção |
| qualquer + `bedrock` | qualquer | não executável | ponto de extensão; falha controlada |
