-- Messages that failed after retries (T-01.5.4). Bodies hold thin envelopes only (D-47).
CREATE TABLE platform.dead_letter (
    id          uuid PRIMARY KEY,
    message_id  uuid,
    type        text,
    exchange    text,
    routing_key text,
    queue       text,
    reason      text,
    body        text        NOT NULL,
    status      text        NOT NULL CHECK (status IN ('NEW','REPLAYED','DISCARDED')),
    received_at timestamptz NOT NULL DEFAULT now(),
    resolved_at timestamptz
);
CREATE INDEX dead_letter_status_idx ON platform.dead_letter (status, received_at DESC);
