# Escala, limites e trade-offs

Este documento separa o que está implementado do que é evolução futura. Nada aqui alega operação real, clientes ou resultados de produção.

## Implementado

| Capacidade | Como | Limite conhecido |
|---|---|---|
| Autenticação | API keys de operador/admin, comparação em tempo constante, fail-fast quando exigidas | Sem usuários, tenants ou OAuth2/OIDC |
| Auditoria de revisão | Revisor, notas, timestamp e bloqueio de estado terminal | Sem histórico completo de eventos |
| Processamento assíncrono | Fila em memória, backpressure, retry e DLQ | Não sobrevive a restart; single-instance |
| Idempotência | Chave hasheada, TTL de 24h, lock por faixa na instância | Sem claim distribuído |
| Rate limiting | Token bucket por IP nas rotas `/api/v1`, memória limitada | Por instância; IP não é identidade |
| Cache de retrieval | Chave hasheada, limite de entradas, invalidação na ingestão | Sem TTL; por instância |
| RAG | Híbrido em memória ou pgvector + full-text; reranking por diversidade | Embeddings locais por hashing; sem cross-encoder |
| Grounding | Citações verificadas contra trechos recuperados | Não prova que cada afirmação é semanticamente sustentada |
| Observabilidade | Actuator/Prometheus, logs com requestId, métricas de provider/citação/jobs | Sem tracing distribuído |
| Evals | 12 casos sintéticos, escalonamento, citações, retrieval | Pequeno, sintético e sem recall@k rotulado por documento |

## Evolução para cliente final

1. **Identidade e tenancy**: OAuth2/OIDC, RBAC por usuário, isolamento por tenant e autorização por recurso.
2. **Fila durável**: SQS/Kafka ou tabela transacional com outbox, visibility timeout, redrive e workers stateless.
3. **Idempotência distribuída**: claim atômico por `(tenant, key)` com TTL e estado de processamento.
4. **Rate limit distribuído**: Redis/API Gateway/WAF por tenant, usuário e plano.
5. **RAG real**: embeddings semânticos versionados, chunking com metadados, busca híbrida, reranker e eval de retrieval com documentos esperados.
6. **Qualidade de IA**: dataset maior e versionado, revisão de respostas, calibração de confiança, testes de regressão por modelo/prompt e orçamento de custo.
7. **Privacidade**: retenção e expurgo, criptografia, minimização do e-mail do solicitante, trilha de auditoria imutável e processo de exclusão.
8. **Operação**: OpenTelemetry, dashboards, alertas, backup/restore testado, migrações versionadas e estratégia de deploy/rollback.
9. **Resiliência do provider**: circuit breaker, fallback controlado e fila de revisão quando o modelo estiver indisponível.

## Trade-offs

- **Monólito modular** em vez de microsserviços: fronteiras por pacote sem custo operacional prematuro.
- **Mock como padrão**: reprodutibilidade e custo zero, sem medir qualidade real de LLM.
- **Confiança por regra**: explicável e ajustável, mas não é probabilidade calibrada.
- **Human-in-the-loop conservador**: mais revisão humana em troca de menos respostas automáticas inseguras.
- **API key antes de OAuth2**: proteção proporcional para serviço interno; insuficiente para SaaS multiusuário.
