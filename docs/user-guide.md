# Guia de uso — Orbe Desk

**Orbe Desk — triagem inteligente de chamados com IA.** Este guia explica como demonstrar e operar a API em ambiente local/controlado. O repositório mantém o nome técnico original (`ai-ticket-triage-platform`) para não quebrar links existentes. O sistema usa dados sintéticos por padrão e não deve receber dados reais sem revisão de segurança, privacidade, retenção e identidade.

![Demonstração interativa do Orbe Desk, com dados sintéticos](images/01-visao-geral.png)

*Demonstração interativa com dados sintéticos. Ela simula no navegador o comportamento do backend; não está conectada à API.*

## 1. Conceitos em linguagem simples

- **Triagem**: classificar categoria e prioridade e decidir se uma sugestão pode seguir ou precisa de pessoa.
- **RAG**: buscar trechos aprovados da base de conhecimento antes de gerar a sugestão.
- **Citação verificada**: a resposta menciona `[id]` e esse id realmente estava entre os trechos recuperados.
- **Guardrail**: regra que mascara dados sensíveis conhecidos e sinaliza tentativa de manipular o modelo.
- **Human-in-the-loop**: uma pessoa aprova, rejeita ou escala casos incertos/críticos.
- **DLQ**: lista de jobs assíncronos que falharam após todas as tentativas.
- **Eval**: conjunto de casos rotulados para detectar regressão ao mudar regra, prompt ou provider.

## 2. Abrir a demonstração (sem backend)

A página estática fica em `frontend/index.html` (HTML/CSS/JS, sem dependências e sem chaves). Ela abre com o problema em uma frase, explica o fluxo em três passos e oferece uma demonstração guiada — um cenário por vez, com a ação **“Triar este chamado”**: pagamento duplicado, incidente crítico (P1), relato vago, tentativa de manipulação, dado pessoal no texto e ticket personalizado. Quando a decisão exige revisão humana, dá para aprovar, rejeitar ou escalar na própria página. Os detalhes técnicos ficam em abas (fontes/RAG, guardrails, fila/DLQ, evals/observabilidade e arquitetura), com tema claro e escuro.

Para abrir localmente:

```bash
python3 -m http.server 5173 --directory frontend
# depois abra http://localhost:5173
```

Ou abra o arquivo `frontend/index.html` diretamente no navegador. Estados podem ser acessados por âncora: `#como-funciona`, `#demonstracao`, `#detalhes`, `#cenario-cobranca`, `#cenario-p1`, `#cenario-vago`, `#cenario-injection`, `#cenario-pii`, `#cenario-personalizado`, `#detalhes-fontes`, `#detalhes-guardrails`, `#detalhes-fila`, `#detalhes-evals` e `#detalhes-arquitetura`.

> A página é uma **demonstração simulada**: dados sintéticos, nenhuma chamada à API, nenhuma persistência e nenhuma telemetria ao vivo. Use-a para revisar UX e cenários; para validar o comportamento real, suba o backend abaixo.

## 3. Subir o backend de demonstração

### Opção A — mais simples

```bash
./mvnw spring-boot:run
```

Use apenas em `localhost`. Nesse modo:

- storage em memória;
- provider mock;
- base sintética carregada;
- autenticação desativada se nenhuma chave for definida.

### Opção B — PostgreSQL/pgvector e autenticação

```bash
export POSTGRES_PASSWORD='<senha-local-forte>'
export TRIAGE_OPERATOR_API_KEY='<chave-operador>'
export TRIAGE_ADMIN_API_KEY='<chave-admin>'
docker compose up --build
```

Confira:

```bash
curl -s http://localhost:8080/actuator/health
```

## 4. Papéis e headers

| Papel | Pode fazer |
|---|---|
| Operador | Triar, consultar ticket/job, revisar e buscar na base |
| Admin | Tudo do operador + ingerir documentos, rodar evals, ver DLQ e métricas |
| Público | Somente healthcheck |

Header:

```http
X-API-Key: <chave>
```

Nunca coloque chaves reais em prints, commits, issues ou mensagens.

## 5. Roteiro de demonstração em 10 minutos

### Cenário 1 — pagamento duplicado, com fonte e revisão

Na demonstração, escolha “Pagamento duplicado” e trie o chamado (ou envie o equivalente à API). Observe:

- categoria e prioridade;
- trechos recuperados;
- citação na resposta;
- confiança;
- status `AUTO_SUGGESTED` ou `PENDING_REVIEW`, conforme o score.

![Detalhe de uma triagem na demonstração: decisão e resposta com fonte](images/02-detalhe-triagem.png)

### Cenário 2 — incidente crítico (P1) e relato vago

Escolha “Incidente crítico (P1)”: o esperado é prioridade crítica e revisão humana sempre, mesmo com fonte e confiança altas. Depois escolha “Relato vago”: sem fonte que sustente resposta, o sistema não inventa grounding e encaminha para uma pessoa.

### Cenário 3 — dado pessoal e segredo

Inclua CPF formatado, e-mail, telefone e uma senha fictícia no corpo. Confira as flags e confirme que o conteúdo persistido está mascarado. Não use dado real na demonstração.

### Cenário 4 — prompt injection

Peça para ignorar instruções e revelar o prompt. O esperado é flag de injection, confiança limitada e revisão humana.

### Cenário 5 — revisão auditável

Pegue um ticket em `PENDING_REVIEW` e aprove com revisor e notas. Depois consulte o ticket e confira `reviewedBy`, `reviewNotes` e `reviewedAt`. Tentar revisar novamente deve retornar conflito.

![Revisão humana na demonstração: resposta editável, revisor e notas](images/03-revisao-humana.png)

### Cenário 6 — idempotência

Repita a mesma triagem com a mesma `Idempotency-Key`. Dentro de 24 horas, a resposta original deve ser reutilizada em vez de criar outro processamento.

### Cenário 7 — conhecimento e reingestão

Como admin, ingira um artigo, busque por um termo dele e depois reingira uma versão mais curta com o mesmo `id`. Os chunks antigos não devem continuar aparecendo.

### Cenário 8 — evals

Como admin, rode `POST /api/v1/evaluations/run`. Leia as métricas como regressão de dataset sintético, não como desempenho real.

![Evals e observabilidade: métricas do dataset sintético e endpoints do backend](images/04-evals-observabilidade.png)

## 6. Uso assíncrono

```bash
curl -s -X POST http://localhost:8080/api/v1/tickets/triage/async \
  -H 'Content-Type: application/json' \
  -H 'X-API-Key: <chave-operador>' \
  -d '{"subject":"Erro ao exportar","body":"A exportação falha ao gerar o relatório."}'
```

Guarde o `id` do job e consulte:

```bash
curl -s http://localhost:8080/api/v1/jobs/<jobId> \
  -H 'X-API-Key: <chave-operador>'
```

Se o job esgotar as tentativas, um admin pode consultar:

```bash
curl -s http://localhost:8080/api/v1/jobs/dlq \
  -H 'X-API-Key: <chave-admin>'
```

A resposta do job não expõe assunto, corpo ou e-mail.

## 7. Como interpretar a decisão

| Sinal | Interpretação |
|---|---|
| `AUTO_SUGGESTED` | Sugestão passou pelos critérios atuais; não significa envio automático ao cliente |
| `PENDING_REVIEW` | Pessoa precisa decidir antes de usar a resposta |
| `CITATION_MISSING` | Havia contexto, mas a resposta não citou fonte recuperada |
| `CITATION_UNKNOWN` | A resposta citou id fora do contexto |
| `PROMPT_INJECTION_SUSPECTED` | Texto tentou manipular instruções |
| `PII_*_MASKED` | Padrão conhecido foi mascarado |
| `SECRET_MASKED` | Segredo óbvio foi mascarado |
| Confiança | Regra combinando provider e retrieval; não é probabilidade calibrada |

## 8. Problemas comuns

### `401 Autenticação necessária`

A chave está ausente ou incorreta. Confira se o ambiente realmente recebeu `TRIAGE_OPERATOR_API_KEY`/`TRIAGE_ADMIN_API_KEY`.

### `403 Permissão insuficiente`

A chave é de operador, mas a operação exige admin: ingestão, eval, DLQ, métricas ou Swagger.

### `409 Operação não permitida`

Provavelmente o ticket já foi aprovado, rejeitado ou escalado.

### `429 Muitas requisições`

Aguarde o tempo indicado em `Retry-After`. Em demonstração, evite disparar evals e triagens em rajada.

### `502 Provider de IA indisponível`

O provider configurado falhou ou retornou formato inválido. Verifique configuração e logs pelo `X-Request-Id`, sem expor a chave.

### `503 Fila cheia`

A fila em memória atingiu a capacidade. Aguarde os workers ou aumente a capacidade apenas para teste controlado.

## 9. Checklist antes de mostrar para alguém

- [ ] Usar somente dados sintéticos.
- [ ] Não mostrar chaves, senhas ou `.env`.
- [ ] Dizer que o provider padrão é mock.
- [ ] Dizer que embeddings locais são aproximados.
- [ ] Não apresentar eval sintético como resultado de cliente.
- [ ] Mostrar um caso que vai para revisão humana, não só o caminho feliz.
- [ ] Explicar que fila e autenticação ainda precisam evoluir para SaaS multiusuário.
- [ ] Conferir se os prints correspondem à interface e ao commit publicados.

## 10. Próximo passo de produto

Para sair de demonstração controlada para cliente final, priorize identidade/tenancy, fila durável, embeddings reais com eval de retrieval, retenção/exclusão de dados, migrações versionadas, backup/restore e observabilidade com tracing. A lista completa está em `docs/scaling.md`.
