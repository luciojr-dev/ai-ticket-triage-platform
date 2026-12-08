CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS knowledge_documents (
    id         TEXT PRIMARY KEY,
    title      TEXT NOT NULL,
    content    TEXT NOT NULL,
    source     TEXT NOT NULL,
    category   TEXT NOT NULL,
    embedding  vector(384) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_knowledge_embedding
    ON knowledge_documents USING hnsw (embedding vector_cosine_ops);

CREATE INDEX IF NOT EXISTS idx_knowledge_full_text
    ON knowledge_documents USING gin (to_tsvector('portuguese', title || ' ' || content));

CREATE TABLE IF NOT EXISTS idempotency_keys (
    key           TEXT PRIMARY KEY,
    response_json TEXT NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS tickets (
    id                 TEXT PRIMARY KEY,
    subject            TEXT NOT NULL,
    body               TEXT NOT NULL,
    requester_email    TEXT,
    category           TEXT NOT NULL,
    priority           TEXT NOT NULL,
    status             TEXT NOT NULL,
    confidence         DOUBLE PRECISION NOT NULL,
    suggested_response TEXT NOT NULL,
    citations          TEXT NOT NULL,
    guardrail_flags    TEXT NOT NULL,
    needs_human_review BOOLEAN NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    reviewed_by        TEXT,
    review_notes       TEXT,
    reviewed_at        TIMESTAMPTZ
);

-- Migração idempotente para bancos criados por versões anteriores do demo.
ALTER TABLE tickets ADD COLUMN IF NOT EXISTS reviewed_by TEXT;
ALTER TABLE tickets ADD COLUMN IF NOT EXISTS review_notes TEXT;
ALTER TABLE tickets ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMPTZ;
CREATE INDEX IF NOT EXISTS idx_tickets_status_created
    ON tickets (status, created_at DESC);
