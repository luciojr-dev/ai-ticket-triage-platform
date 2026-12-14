# Orbe Desk

**Triagem inteligente de chamados com IA.**

Equipes de suporte perdem tempo classificando chamados repetitivos — e automatizar sem fonte cria risco.

O Orbe Desk **classifica o chamado, busca a resposta na base de conhecimento aprovada e sugere um texto com citação verificável**. Quando há incerteza, dado pessoal, tentativa de manipulação ou criticidade, quem decide é uma pessoa — não o modelo.

> **Projeto de portfólio com dados sintéticos.** Não há clientes, operação real ou métricas de produção neste repositório. O objetivo é demonstrar, de forma executável e honesta, como estruturar IA aplicada com controles de segurança, qualidade e operação.
>
> O repositório mantém o nome técnico original (`ai-ticket-triage-platform`) para não quebrar links existentes; **Orbe Desk** é o nome de exibição do produto.

![Demonstração interativa do Orbe Desk, com dados sintéticos](docs/images/01-visao-geral.png)

*Demonstração interativa (frontend estático em `frontend/`), com dados sintéticos e sem backend conectado. Ela espelha no navegador as regras do backend Java descrito abaixo.*

## Como funciona

1. **Protege e entende o chamado.** Antes de qualquer modelo: dados pessoais e segredos conhecidos são mascarados, tentativas de manipulação (prompt injection) são sinalizadas e o chamado é classificado por categoria e prioridade.
2. **Busca a resposta com fonte.** Uma busca híbrida (vetorial + lexical) recupera trechos da base aprovada. A sugestão só vale se citar um trecho que realmente foi recuperado — citação inventada é rejeitada.
3. **Decide com humano no circuito.** Confiança e fonte suficientes geram uma sugestão automática (`AUTO_SUGGESTED`). Caso crítico (P1), incerto, sem fonte ou manipulado vai para revisão humana (`PENDING_REVIEW`): aprovar, rejeitar ou escalar, com trilha de auditoria.

## Demonstração guiada

A pasta [`frontend/`](frontend/) contém uma página estática (HTML/CSS/JS, sem dependências e sem chaves de API) que apresenta o problema, o fluxo em três passos e uma demonstração guiada: um cenário por vez, com uma ação clara — **“Triar este chamado”**.

Cenários prontos: pagamento duplicado, incidente crítico (P1), relato vago, tentativa de manipulação, dado pessoal no texto e ticket personalizado. Quando a decisão exige revisão humana, a própria demonstração permite aprovar, rejeitar ou escalar. Os detalhes técnicos ficam em abas: fontes/RAG com scores híbridos, guardrails, fila/DLQ, evals/observabilidade e arquitetura. Há tema claro e escuro.

Para abrir localmente:

```bash
python3 -m http.server 5173 --directory frontend
# depois abra http://localhost:5173
```

Também é possível abrir `frontend/index.html` diretamente no navegador. Estados podem ser acessados por âncora, por exemplo `#cenario-p1` (demonstração já triada) e `#detalhes-evals` (aba técnica). Por ser estática, a pasta pode ser publicada futuramente em hospedagem de arquivos estáticos (por exemplo, Vercel), mas **nada está publicado a partir deste repositório neste momento**.

> **Demonstração simulada ≠ backend real.** A página usa dados sintéticos e reproduz no navegador o comportamento esperado (classificação, guardrails, mascaramento de PII, citações, revisão humana, fila/retry/DLQ e evals). Ela não chama a API Java, não persiste dados e não exibe telemetria ao vivo. O backend real é a API Spring Boot descrita abaixo, executável localmente com provider mock ou OpenAI opcional.

O roteiro de revisão está no [guia de uso](docs/user-guide.md).

![Detalhe de uma triagem na demonstração: decisão e resposta sugerida com fonte](docs/images/02-detalhe-triagem.png)

*Detalhe de uma triagem na demonstração: categoria, prioridade, confiança, decisão e resposta sugerida com citação verificada.*

## Para quem é

- Times de suporte que querem priorizar chamados e sugerir respostas com fonte.
- Operações que precisam manter humano no circuito em casos críticos ou incertos.
- Engenheiros avaliando RAG, guardrails, idempotência, filas e observabilidade em um monólito modular Java.

Não é um help desk completo: não inclui canais de atendimento, SLA contratual, multi-tenancy, faturamento ou identidade de usuários finais. Automatizar sem controle criaria os riscos que este desenho evita: resposta inventada, exposição de dados pessoais, escalonamento incorreto e ausência de trilha de decisão.

## Fluxo técnico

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
| Pagamento duplicado | Classifica como billing, cita a fonte e exige revisão pela prioridade alta |
| Incidente crítico (P1) | Prioridade crítica e `PENDING_REVIEW` sempre, mesmo com fonte e confiança altas |
| Relato vago / sem fonte suficiente | Não inventa grounding; encaminha para humano |
| CPF/e-mail/telefone no texto | Mascara antes do provider e da persistência do conteúdo |
| Prompt injection | Sinaliza, limita confiança e força revisão |
| Ticket personalizado | As mesmas regras decidem sobre o texto que você escrever na demonstração |
| Retry com mesma `Idempotency-Key` | Retorna a resposta original dentro do TTL |
| Falha repetida no job | Retry com backoff e envio à DLQ |

![Revisão humana na demonstração: resposta editável, revisor e notas](docs/images/03-revisao-humana.png)

*Revisão humana na demonstração: aprovar, rejeitar ou escalar com revisor, notas e trilha de auditoria.*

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
