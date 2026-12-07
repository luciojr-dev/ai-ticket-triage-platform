# Plano de escala e trade-offs

Este documento separa o que está **implementado e testável** neste repositório do que é **evolução de produção**. Nada aqui é alegação de operação real.

## Implementado hoje

| Capacidade | Como | Limite conhecido |
|---|---|---|
| Processamento assíncrono | Fila em memória com workers, backpressure (capacidade limitada → 503), retry com backoff exponencial e DLQ | Não sobrevive a restart; single-instance |
| Idempotência | Header `Idempotency-Key` com resposta armazenada (memória ou PostgreSQL) | Sem TTL/expiração das chaves |
| Rate limiting | Token bucket por IP nos endpoints de triagem (429 + `Retry-After`) | Por instância; sem identidade de cliente |
| Cache de retrieval | Cache em memória por consulta, invalidado na ingestão | Sem TTL; por instância |
| Observabilidade | Actuator/Prometheus, métricas de triagem/jobs/DLQ, logs estruturados com `requestId` | Sem tracing distribuído |
| Segurança de entrada | Validação, limites de tamanho, máscara de PII, detecção de prompt injection, headers de segurança | Sem autenticação/autorização |
| RAG | Busca híbrida em memória ou pgvector (HNSW), citações obrigatórias na resposta | Embeddings locais aproximados |
| Evals | Dataset rotulado, acurácia, precisão/recall de escalonamento, cobertura de citações | Dataset pequeno e sintético |

## Evolução para produção (desenho, não implementado)

1. **Fila gerenciada**: trocar a fila em memória por SQS (visibility timeout, DLQ nativa, redrive) ou Kafka (particionamento por tenant, replay). Workers stateless escalam horizontalmente; a interface `TriageJobProcessor` permanece.
2. **Idempotência distribuída**: tabela com TTL e unicidade por `(tenant, key)`, ou Redis com `SET NX` + expiração.
3. **Rate limiting distribuído**: Redis (sliding window) ou API Gateway/WAF por API key/tenant, com cotas por plano.
4. **Cache compartilhado**: Redis para retrieval/embeddings com TTL e invalidação por versão da base.
5. **Embeddings reais + reranking**: provider de embeddings (OpenAI/Bedrock Titan), busca híbrida vetor + full-text no pgvector e reranker; medir recall@k/MRR no eval.
6. **Segurança**: OAuth2/JWT, autorização por tenant, auditoria de revisões humanas, criptografia em repouso e política de retenção de PII.
7. **Observabilidade completa**: OpenTelemetry (traces da triagem ponta a ponta), dashboards de qualidade (taxa de aprovação humana, confiança média, drift) e alertas de DLQ/latência/custo por provider.
8. **Resiliência do provider**: timeout, circuit breaker e fallback entre providers (ex.: Bedrock → OpenAI → fila de revisão humana), com orçamento de custo por tenant.

## Trade-offs assumidos

- **Monólito modular** em vez de microsserviços: fronteiras claras por pacote (`ai`, `knowledge`, `jobs`, `guardrails`) sem custo operacional prematuro; extração futura segue essas fronteiras.
- **Mock determinístico como padrão**: reprodutibilidade e custo zero para desenvolvimento/evals, ao preço de não medir qualidade real de LLM localmente.
- **Confiança calibrada por regra** em vez de modelo de calibração: simples, explicável e ajustável pelo eval; evolui para calibração estatística com dados rotulados reais.
- **Human-in-the-loop conservador**: mais revisões humanas em troca de menos respostas automáticas erradas — a métrica de precisão/recall do escalonamento existe para equilibrar isso com dados.
