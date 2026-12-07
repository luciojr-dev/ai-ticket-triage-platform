# AI Ticket Triage Platform

Plataforma de **triagem inteligente de chamados** com RAG, classificação, sugestão de resposta com citações, guardrails, human-in-the-loop e avaliação offline (evals).

> **Projeto de portfólio** de Lucio Junior (Software Engineer — Java/Spring Boot, APIs, AWS e IA aplicada). Foco em **engenharia de software e IA em produção**: arquitetura assíncrona, idempotência, resiliência, observabilidade e avaliação. Usa **dados sintéticos de exemplo**; não é um sistema em produção, não tem clientes e nenhuma métrica aqui é resultado real de operação.

## O problema

Times de suporte gastam tempo classificando chamados repetitivos (senha, fatura, erro conhecido, "como faço X?") e procurando a resposta certa na base de conhecimento. Automatizar sem controle é arriscado: o modelo pode inventar resposta, vazar dado pessoal ou escalar errado.

Este projeto mostra um pipeline defensável para esse problema:

1. **Guardrails de entrada** — mascara PII (CPF, e-mail, telefone) antes de qualquer chamada ao LLM e sinaliza tentativa de prompt injection.
2. **RAG com citações** — recupera trechos da base de conhecimento (busca híbrida em memória ou pgvector) e a resposta sugerida cita os documentos usados.
3. **Classificação estruturada** — categoria, prioridade e confiança, via provider de LLM abstraído.
4. **Human-in-the-loop** — baixa confiança, prioridade alta/crítica, ausência de contexto ou injection ⇒ revisão humana obrigatória (`PENDING_REVIEW`), com endpoints de aprovar/rejeitar/escalar.
5. **Evals** — dataset sintético rotulado mede acurácia de categoria/prioridade, precisão/recall do escalonamento e cobertura de citações, para detectar regressão ao trocar modelo/provider.

## Arquitetura

```mermaid
flowchart LR
    A[Cliente / help desk / API] -->|POST /api/v1/tickets/triage| B[Guardrails<br/>PII + injection]
    B --> C[RAG<br/>busca híbrida ou pgvector]
    C --> D[LlmProvider<br/>mock | OpenAI | Bedrock]
    D --> E[Confiança calibrada]
    E -->|alta confiança| F[AUTO_SUGGESTED]
    E -->|baixa confiança / crítico| G[PENDING_REVIEW<br/>human-in-the-loop]
    H[(PostgreSQL + pgvector<br/>profile postgres)] --- C
    I[Dataset de eval] --> J[POST /api/v1/evaluations/run]
```

Detalhes em [docs/architecture.md](docs/architecture.md) e providers em [docs/providers.md](docs/providers.md).

## Stack

- **Java 21 + Spring Boot 3.4** (Web, Validation, Actuator, JDBC)
- **PostgreSQL + pgvector** via Docker Compose (profile `postgres`); modo padrão em memória
- **Provider de LLM abstraído**: mock determinístico (padrão, sem chave), adaptador OpenAI e ponto de extensão AWS Bedrock
- **Embeddings locais** por feature hashing (384d) para rodar/testar sem custo; interface pronta para provider real
- **Observabilidade**: Actuator health/metrics/Prometheus, logs estruturados `key=value` com `requestId`
- **OpenAPI/Swagger UI**, testes JUnit 5 + MockMvc, CI no GitHub Actions
- **Resiliência**: fila assíncrona com backpressure, retry com backoff e DLQ; idempotência por `Idempotency-Key`; rate limiting por IP; cache de retrieval
- Script **Python** de ingestão como exemplo de integração via API

## Como rodar

### Sem banco e sem chave (modo mock)

```bash
./mvnw spring-boot:run
```

A API sobe em `http://localhost:8080` com a base de conhecimento sintética carregada automaticamente. Swagger UI em `http://localhost:8080/swagger-ui.html`.

### Com PostgreSQL + pgvector

```bash
docker compose up --build
```

Sobe o banco (`pgvector/pgvector:pg16`) e a aplicação com o profile `postgres` (schema criado automaticamente, busca vetorial com índice HNSW).

### Provider real (opcional)

```bash
TRIAGE_LLM_PROVIDER=openai OPENAI_API_KEY=... ./mvnw spring-boot:run
```

## Exemplos

Triar um chamado:

```bash
curl -s -X POST http://localhost:8080/api/v1/tickets/triage \
  -H 'Content-Type: application/json' \
  -d '{"subject":"Esqueci minha senha","body":"Não consigo entrar na conta, como redefino a senha?","requesterEmail":"user@example.com"}'
```

Resposta (resumo): categoria `ACCESS`, resposta sugerida citando `[kb-acesso-senha]`, confiança, flags de guardrail e `needsHumanReview`.

Revisão humana:

```bash
curl -s -X POST http://localhost:8080/api/v1/tickets/<ticketId>/review \
  -H 'Content-Type: application/json' \
  -d '{"action":"APPROVE","reviewer":"atendente","finalResponse":"Resposta final..."}'
```

Ingerir documento na base e buscar:

```bash
curl -s -X POST http://localhost:8080/api/v1/knowledge/documents \
  -H 'Content-Type: application/json' \
  -d '{"id":"kb-novo","title":"Novo artigo","content":"Conteúdo do artigo...","source":"help-center","category":"HOW_TO"}'

curl -s 'http://localhost:8080/api/v1/knowledge/search?q=redefinir+senha&topK=4'
```

Rodar a avaliação:

```bash
curl -s -X POST http://localhost:8080/api/v1/evaluations/run
# ou
./scripts/run-eval.sh
```

Saúde e métricas: `GET /actuator/health`, `GET /actuator/prometheus`.

## Testes

```bash
./mvnw test
```

Cobrem guardrails (PII/injection), busca na base, pipeline de triagem (classificação com citação, escalonamento crítico, injection, revisão humana), avaliação e endpoints via MockMvc.

## Decisões técnicas

- **Mock determinístico como padrão**: o projeto roda e é testável sem chave/custo, e o contrato (JSON estruturado + grounding com citações) é o mesmo esperado de um LLM real.
- **Confiança calibrada**: combina a confiança do provider com o score de recuperação; injection derruba a confiança e força revisão humana.
- **Human-in-the-loop por regra explícita**, não só por threshold: prioridade alta/crítica e ausência de contexto sempre escalam.
- **Storage intercambiável**: memória (demo/teste) ou PostgreSQL/pgvector (persistência + busca vetorial) atrás das mesmas interfaces.
- **PII mascarada antes do LLM** e corpo do chamado persistido já sanitizado.

## Limitações (honestas)

- Embeddings locais por hashing são uma aproximação para demo/teste — não têm a qualidade semântica de um modelo de embeddings real.
- O provider mock classifica por regras; serve para validar o pipeline, não para medir qualidade de um LLM.
- O adaptador Bedrock é um ponto de extensão documentado (AWS SDK + IAM), não uma implementação executável neste repositório.
- Sem autenticação/autorização na API, sem rate limiting e sem fila assíncrona — necessários antes de qualquer uso real.
- Dataset de eval pequeno e sintético; em produção seria maior, versionado e com casos reais anonimizados.

## Próximos passos

- Embeddings reais (OpenAI/Bedrock Titan) + reranking dos trechos recuperados
- Busca híbrida no pgvector (vetor + full-text) e avaliação de retrieval (recall@k, MRR)
- Fila gerenciada (SQS/Kafka) substituindo a fila em memória, com workers stateless e webhook de retorno ao help desk
- Autenticação (OAuth2/JWT), rate limiting e auditoria de revisões
- Dashboard de qualidade: taxa de aprovação humana, confiança média, drift de categorias

## Processamento assíncrono e resiliência

Além da triagem síncrona, a API aceita trabalho assíncrono com fila, retry e DLQ:

```bash
# Enfileirar (202 Accepted)
curl -s -X POST http://localhost:8080/api/v1/tickets/triage/async \
  -H 'Content-Type: application/json' \
  -d '{"subject":"Sistema fora do ar","body":"Urgente, ninguém consegue trabalhar."}'

# Consultar o job e a DLQ
curl -s http://localhost:8080/api/v1/jobs/<jobId>
curl -s http://localhost:8080/api/v1/jobs/dlq
```

Retries do cliente são seguros com idempotência:

```bash
curl -s -X POST http://localhost:8080/api/v1/tickets/triage \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: pedido-123' \
  -d '{"subject":"Esqueci minha senha","body":"Como redefino a senha?"}'
```

Trade-offs, limites atuais e plano de escala (SQS/Kafka, Redis, tracing, autenticação) em [docs/scaling.md](docs/scaling.md).

## Scripts

- `scripts/seed_knowledge.py` — ingestão de documento via API (Python, somente stdlib)
- `scripts/run-eval.sh` — roda a avaliação e resume as métricas

## Licença

MIT — ver [LICENSE](LICENSE).
