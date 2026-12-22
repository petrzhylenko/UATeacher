-- Attempts and responses (ARCH-02 §10, S-08.4, D-104). Hints (hint_event) come with T-08.4.2.
CREATE TABLE work.task_attempt (
    id                  uuid PRIMARY KEY,
    task_id             uuid        NOT NULL REFERENCES work.learning_task (id),
    attempt_no          int         NOT NULL CHECK (attempt_no > 0),
    variant_no          int         NOT NULL,
    status              text        NOT NULL CHECK (status IN ('DRAFT','SUBMITTED','EVALUATED')),
    learning_session_id uuid,                                               -- tutoring.learning_session (no FK: E2)
    started_at          timestamptz NOT NULL,
    submitted_at        timestamptz,
    hints_used          int         NOT NULL DEFAULT 0,
    version             int         NOT NULL DEFAULT 0,
    UNIQUE (task_id, attempt_no),
    CHECK ((status = 'DRAFT') = (submitted_at IS NULL))
);
-- at most one open attempt per task
CREATE UNIQUE INDEX task_attempt_one_draft_uq ON work.task_attempt (task_id) WHERE status = 'DRAFT';

CREATE TABLE work.attempt_item_response (
    attempt_id     uuid NOT NULL REFERENCES work.task_attempt (id),
    task_item_id   uuid NOT NULL REFERENCES work.task_item (id),
    response       jsonb,
    media_asset_id uuid REFERENCES platform.media_asset (id),
    transcript     text,                                                    -- STT for VOICE_ANSWER/DICTATION
    ocr_text       text,
    ocr_confidence numeric(4, 3),
    answered_at    timestamptz,
    PRIMARY KEY (attempt_id, task_item_id)
);

-- Responses change only while their attempt is a DRAFT.
CREATE OR REPLACE FUNCTION work.reject_submitted_response_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM work.task_attempt a
               WHERE a.id = COALESCE(NEW.attempt_id, OLD.attempt_id) AND a.status <> 'DRAFT') THEN
        RAISE EXCEPTION 'attempt is submitted';
    END IF;
    RETURN COALESCE(NEW, OLD);
END $$;
CREATE TRIGGER attempt_item_response_draft_only
    BEFORE INSERT OR UPDATE OR DELETE ON work.attempt_item_response
    FOR EACH ROW EXECUTE FUNCTION work.reject_submitted_response_change();
