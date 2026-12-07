#!/usr/bin/env bash
# Roda a avaliação offline contra a API local e resume as métricas.
set -euo pipefail
BASE_URL="${BASE_URL:-http://localhost:8080}"
curl -s -X POST "$BASE_URL/api/v1/evaluations/run" \
  | python3 -c "import json,sys; r=json.load(sys.stdin); print({k:v for k,v in r.items() if k!='cases'})"
