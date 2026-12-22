-- Parent channel (ARCH-02 §14, S-18.1, S-18.2, D-110).

-- One row per message to one parent's binding. dedup_key makes a repeated trigger (redelivered event, rerun job) a
-- no-op; the sender retries with backoff until SENT or FAILED.
CREATE TABLE comms.notification (
    id                  uuid PRIMARY KEY,
    household_id        uuid        NOT NULL REFERENCES iam.household (id),
    recipient_parent_id uuid        NOT NULL REFERENCES iam.parent (id),
    binding_id          uuid        NOT NULL REFERENCES iam.channel_binding (id),
    channel             text        NOT NULL CHECK (channel IN ('TELEGRAM', 'EMAIL')),
    notification_type   text        NOT NULL,
    payload             jsonb       NOT NULL,
    body                text        NOT NULL,
    dedup_key           text        NOT NULL UNIQUE,
    status              text        NOT NULL CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'CANCELLED')),
    attempts            int         NOT NULL DEFAULT 0,
    next_attempt_at     timestamptz NOT NULL,
    last_error          text,
    sent_at             timestamptz,
    created_at          timestamptz NOT NULL
);

CREATE INDEX notification_due_idx ON comms.notification (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX notification_household_idx ON comms.notification (household_id, created_at DESC);

-- Reports: facts computed from Postgres are the truth; the narrative is optional AI text over those facts.
CREATE TABLE comms.report (
    id                     uuid PRIMARY KEY,
    household_id           uuid        NOT NULL REFERENCES iam.household (id),
    student_id             uuid        NOT NULL REFERENCES profile.student (id),
    report_type            text        NOT NULL CHECK (report_type IN ('DAILY', 'WEEKLY', 'ON_DEMAND', 'DETAILED_EMAIL')),
    period_from            timestamptz NOT NULL,
    period_to              timestamptz NOT NULL CHECK (period_to > period_from),
    facts                  jsonb       NOT NULL,
    narrative_uk           text,
    narrative_ref          text,
    narrative_failure      text,
    media_asset_id         uuid,
    status                 text        NOT NULL CHECK (status IN ('GENERATING', 'READY', 'SENT', 'FAILED')),
    requested_by_parent_id uuid REFERENCES iam.parent (id),
    created_at             timestamptz NOT NULL,
    UNIQUE (student_id, report_type, period_from)
);

CREATE INDEX report_household_idx ON comms.report (household_id, created_at DESC);
