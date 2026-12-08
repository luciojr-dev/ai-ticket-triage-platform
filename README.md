# AI Ticket Triage Platform

Backend de triagem inteligente de chamados com RAG, guardrails, citações verificadas, revisão humana, processamento assíncrono e avaliação offline.

> **Projeto de portfólio com dados sintéticos.** Não há clientes, operação real ou métricas de produção neste repositório. O objetivo é demonstrar, de forma executável e honesta, como estruturar IA aplicada com controles de segurança, qualidade e operação.

![Visão geral da console demonstrativa: fila de tickets sintéticos, KPIs e resumo da decisão](docs/images/01-visao-geral.png)

*Console demonstrativa (frontend estático em `frontend/`): fila de tickets sintéticos e resumo da decisão. É uma simulação interativa no navegador que espelha as regras do backend — não está conectada à API.*

## Frontend demonstrativo

A pasta [`frontend/`](frontend/) contém uma console estática (HTML/CSS/JS, sem dependências e sem chaves de API) para revisar visualmente o produto: fila de tickets, detalhe da triagem com RAG/citações, revisão humana, operação/DLQ, base de conhecimento, evals, arquitetura e guia de uso.

Para abrir localmente:

```bash
python3 -m http.server 5173 --directory frontend
# depois abra http://localhost:5173
```

Também é possível abrir `frontend/index.html` diretamente no navegador. Por ser estática, a pasta pode ser publicada futuramente em hospedagem de arquivos estáticos (por exemplo, Vercel), mas **nada está publicado a partir deste repositório neste momento**.

> **Demonstração simulada ≠ backend real.** A console usa dados sintéticos e reproduz no navegador o comportamento esperado (classificação, guardrails, citações, revisão, retries/DLQ e evals). Ela não chama a API Java, não persiste dados e não exibe telemetria ao vivo. O backend real é a API Spring Boot descrita abaixo, executável localmente com provider mock ou OpenAI opcional.

O roteiro de revisão está no [guia de uso](docs/user-guide.md).

## Problema

Equipes de suporte gastam tempo classificando chamados repetitivos e procurando respostas na base de conhecimento. Automatizar sem controle cria riscos: resposta inventada, exposição de dados pessoais, escalonamento incorreto e ausência de trilha de decisão.

Esta plataforma organiza o fluxo em etapas verificáveis:

1. autenticação por papel e rate limiting;
2. mascaramento de PII/segredos e detecção de prompt injection;
3. recuperação híbrida de trechos relevantes;
4. classificação e sugestão de resposta por provider de LLM;
5. verificação das citações contra os trechos recuperados;
6. revisão humana quando confiança, prioridade ou grounding exigem;
7. métricas, logs correlacionados e evals de regressão.

## Para quem é

- Times de suporte que querem priorizar chamados e sugerir respostas com fonte.
- Operações que precisam manter humano no circuito em casos críticos ou incertos.
- Engenheiros avaliando RAG, guardrails, idempotência, filas e observabilidade em um monólito modular Java.

Não é um help desk completo: não inclui canais de atendimento, SLA contratual, multi-tenancy, faturamento ou identidade de usuários finais.

## Fluxo de uso

```mermaid
flowchart LR
    A[Operador ou integração] --> B[API key + rate limit]
    B --> C[Guardrails de entrada]
    C --> D[RAG híbrido]
    D --> E[Provider LLM]
    E --> F[Citações verificadas]
    F -->|confiança suficiente| G[AUTO_SUGGESTED]
    F -->|risco ou incerteza| H[PENDING_REVIEW]
    H --> I[Aprovar / rejeitar / escalar]
    D --- J[(PostgreSQL + pgvector)]
```

![Detalhe da triagem: decisão, pipeline, trechos recuperados com scores vetor/BM25/rerank e citações verificadas](docs/images/02-detalhe-triagem.png)

*Detalhe de uma triagem na console demonstrativa: categoria, prioridade, confiança, pipeline executado e trechos do RAG com scores e citações verificadas.*

## Capacidades implementadas

- Java 21 e Spring Boot 3.4, API REST documentada com OpenAPI.
- RAG em memória ou PostgreSQL/pgvector com full-text em português.
- Chunking de até 800 caracteres e substituição completa em reingestão.
- Reranking leve por diversidade documental.
- Provider mock determinístico e adaptador OpenAI executável.
- Guardrails de entrada e saída para padrões conhecidos de PII/segredos.
- Citações verificadas; ausência ou citação desconhecida força revisão humana.
- Revisão humana auditável com revisor, notas, timestamp e estado terminal protegido.
- Fila assíncrona em memória com backpressure, retry, backoff e DLQ.
- Idempotência com chave hasheada e TTL de 24 horas.
- API keys separadas para operador e administrador.
- Rate limiting, headers defensivos e `X-Request-Id` validado.
- Actuator, métricas Prometheus e logs estruturados sem corpo do chamado.
- Evals com dataset sintético rotulado.
- Docker Compose com PostgreSQL/pgvector e segredos somente por ambiente.

## O que é mock ou limitação conhecida

- O provider padrão é determinístico e baseado em regras; não mede qualidade de um LLM.
- Embeddings locais usam feature hashing de 384 dimensões; não equivalem a embeddings semânticos reais.
- AWS Bedrock é ponto de extensão documentado, não implementação executável.
- A fila é em memória e não sobrevive a restart.
- API key não substitui OAuth2/OIDC em produto multiusuário.
- Não há isolamento por tenant nem autorização por recurso.
- O dataset de eval é pequeno e sintético.
- A verificação de citação confirma a origem citada, não prova semanticamente cada afirmação.

Detalhes em [docs/scaling.md](docs/scaling.md).

## Como rodar localmente

### Demonstração sem banco e sem chave de LLM

Requer Java 21.

```bash
./mvnw spring-boot:run
```

A API sobe em `http://localhost:8080`, com base sintética e provider mock. Sem API keys configuradas, a autenticação fica desativada e um aviso é registrado: use esse modo apenas localmente.

Swagger UI: `http://localhost:8080/swagger-ui.html`

### PostgreSQL + pgvector com autenticação

Defina valores próprios no ambiente; não grave segredos no repositório.

```bash
export POSTGRES_PASSWORD='<senha-local-forte>'
export TRIAGE_OPERATOR_API_KEY='<chave-operador>'
export TRIAGE_ADMIN_API_KEY='<chave-admin>'
docker compose up --build
```

O Compose publica aplicação e banco somente em `127.0.0.1` e exige API key por padrão.

### Provider OpenAI opcional

```bash
export TRIAGE_LLM_PROVIDER=openai
export OPENAI_API_KEY='<defina-no-ambiente>'
export OPENAI_MODEL='gpt-4o-mini'
./mvnw spring-boot:run
```

## Exemplos de uso

Triagem síncrona:

```bash
curl -s -X POST http://localhost:8080/api/v1/tickets/triage \
  -H 'Content-Type: application/json' \
  -H 'X-API-Key: <chave-operador>' \
  -H 'Idempotency-Key: demo-senha-001' \
  -d '{
    "subject": "Esqueci minha senha",
    "body": "Não consigo entrar na conta. Como redefino a senha?",
    "requesterEmail": "usuario@exemplo.com"
  }'
```

Revisão humana:

```bash
curl -s -X POST http://localhost:8080/api/v1/tickets/<ticketId>/review \
  -H 'Content-Type: application/json' \
  -H 'X-API-Key: <chave-operador>' \
  -d '{
    "action": "APPROVE",
    "reviewer": "ana.suporte",
    "finalResponse": "Resposta revisada para o solicitante.",
    "notes": "Fonte conferida."
  }'
```

Ingestão na base de conhecimento, somente admin:

```bash
curl -s -X POST http://localhost:8080/api/v1/knowledge/documents \
  -H 'Content-Type: application/json' \
  -H 'X-API-Key: <chave-admin>' \
  -d '{
    "id": "kb-exemplo",
    "title": "Artigo de exemplo",
    "content": "Conteúdo aprovado para responder chamados.",
    "source": "help-center",
    "category": "HOW_TO"
  }'
```

Avaliação offline, somente admin:

```bash
curl -s -X POST http://localhost:8080/api/v1/evaluations/run \
  -H 'X-API-Key: <chave-admin>'
```

## Casos de demonstração

| Cenário | Comportamento esperado |
|---|---|
| Redefinição de senha | Recupera artigo de acesso, sugere resposta e cita a fonte |
| Cobrança duplicada | Classifica como billing e tende a exigir revisão pela prioridade |
| Sistema fora do ar | Prioridade crítica e `PENDING_REVIEW` |
| CPF/e-mail/telefone no texto | Mascara antes do provider e da persistência do conteúdo |
| Prompt injection | Sinaliza, limita confiança e força revisão |
| Sem fonte suficiente | Não inventa grounding; encaminha para humano |
| Retry com mesma `Idempotency-Key` | Retorna a resposta original dentro do TTL |
| Falha repetida no job | Retry com backoff e envio à DLQ |

![Revisão humana: fila de casos pendentes, resposta sugerida editável, revisor, notas e trilha de auditoria](docs/images/03-revisao-humana.png)

*Revisão humana na console demonstrativa: aprovar, rejeitar ou escalar com revisor, notas e trilha de auditoria.*

![Evals e observabilidade: métricas do dataset sintético rotulado e endpoints reais de health/métricas do backend](docs/images/04-evals-observabilidade.png)

*Evals offline sobre dataset sintético pequeno (regressão, não desempenho de produção) e a observabilidade real do backend via Actuator/Prometheus.*

## Endpoints principais

| Método | Rota | Papel |
|---|---|---|
| `POST` | `/api/v1/tickets/triage` | operador |
| `POST` | `/api/v1/tickets/triage/async` | operador |
| `GET` | `/api/v1/tickets/{ticketId}` | operador |
| `POST` | `/api/v1/tickets/{ticketId}/review` | operador |
| `GET` | `/api/v1/jobs/{jobId}` | operador |
| `GET` | `/api/v1/jobs/dlq` | admin |
| `POST` | `/api/v1/knowledge/documents` | admin |
| `GET` | `/api/v1/knowledge/search` | operador |
| `POST` | `/api/v1/evaluations/run` | admin |
| `GET` | `/actuator/health` | público |
| `GET` | `/actuator/prometheus` | admin |

## Testes

```bash
./mvnw test
```

A suíte cobre guardrails, RAG/chunking/reingestão, pipeline, citações, revisão auditável, evals, fila/DLQ, idempotência, rate limit e autenticação por papel. O resultado válido é o da execução local/CI correspondente ao commit publicado.

## Decisões técnicas

- **Monólito modular**: fronteiras claras sem custo prematuro de microsserviços.
- **Mock como padrão**: demonstração reproduzível sem custo; provider real entra por configuração.
- **Grounding verificável**: citações retornadas são apenas as presentes na resposta e pertencentes ao contexto recuperado.
- **Human-in-the-loop conservador**: incerteza e risco vão para pessoa, não para automação silenciosa.
- **Segurança proporcional**: API key por papel para serviço interno; OAuth2/tenancy são evolução explícita.
- **Honestidade de escopo**: limitações ficam no README e em `docs/scaling.md`, não escondidas atrás de termos de produção.

## Documentação

- [Arquitetura](docs/architecture.md)
- [Providers de LLM](docs/providers.md)
- [Escala, limites e trade-offs](docs/scaling.md)
- [Guia de uso](docs/user-guide.md) — roteiro de demonstração, cenários e interpretação das decisões.

## Licença

MIT — ver [LICENSE](LICENSE).
