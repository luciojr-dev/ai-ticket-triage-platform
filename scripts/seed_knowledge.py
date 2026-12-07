#!/usr/bin/env python3
"""Exemplo de ingestão da base de conhecimento via API (somente stdlib).

Uso:
    python3 scripts/seed_knowledge.py [base_url]

Envia um documento de exemplo para POST /api/v1/knowledge/documents.
Em um cenário real, este script leria artigos de um help center/Notion/Confluence
e faria a sincronização periódica (ex.: job agendado).
"""

import json
import sys
import urllib.request

BASE_URL = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"

document = {
    "id": "kb-exemplo-integracao",
    "title": "Integração via API e webhooks",
    "content": (
        "A API REST aceita autenticação por token Bearer. Webhooks podem ser "
        "configurados em Configurações > Integrações, com assinatura HMAC para "
        "validar a origem dos eventos."
    ),
    "source": "script-exemplo",
    "category": "HOW_TO",
}

request = urllib.request.Request(
    f"{BASE_URL}/api/v1/knowledge/documents",
    data=json.dumps(document).encode("utf-8"),
    headers={"Content-Type": "application/json"},
    method="POST",
)
with urllib.request.urlopen(request) as response:
    print(response.status, response.read().decode("utf-8"))
