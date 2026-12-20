-- Traceability of every model call (X5, ARCH-02 §14, P9 columns).
CREATE TABLE ai.model_invocation (
    id                  uuid PRIMARY KEY,
    household_id        uuid        NOT NULL,
    agent               text        NOT NULL CHECK (agent IN ('CURRICULUM','ASSESSMENT','TEACHER','READING','PLANNER','PARENT_ASSISTANT')),
    purpose             text        NOT NULL,
    provider            text        NOT NULL,
    model               text        NOT NULL,
    prompt_version      text        NOT NULL,
    prompt_hash         text        NOT NULL,
    schema_version      text,
    served_model        text,
    effort              text,
    attempt             smallint    NOT NULL DEFAULT 1,
    sample_index        smallint,
    input_tokens        int,
    output_tokens       int,
    cache_read_tokens   int,
    cache_write_tokens  int,
    cost_usd            numeric(10, 6),
    latency_ms          int,
    status              text        NOT NULL CHECK (status IN ('OK','ERROR','REFUSED','TIMEOUT','INVALID_OUTPUT')),
    stop_reason         text,
    refusal_category    text,
    provider_request_id text,
    related_entity_type text,
    related_entity_id   uuid,
    trace_ref           text,
    created_at          timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX model_invocation_household_idx ON ai.model_invocation (household_id, created_at);
CREATE INDEX model_invocation_purpose_idx ON ai.model_invocation (agent, purpose, created_at);
CREATE INDEX model_invocation_entity_idx ON ai.model_invocation (related_entity_type, related_entity_id);
