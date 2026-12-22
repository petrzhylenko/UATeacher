-- Trainer hints (T-08.4.2, ARCH-02 work.hint_event, A5, D-112).
CREATE TABLE work.hint_event (
    id                  uuid PRIMARY KEY,
    attempt_id          uuid        NOT NULL REFERENCES work.task_attempt (id),
    task_item_id        uuid REFERENCES work.task_item (id),
    hint_level          smallint    NOT NULL CHECK (hint_level BETWEEN 1 AND 3),  -- 1 nudge, 2 method, 3 worked step
    content_uk          text        NOT NULL,
    requested_at        timestamptz NOT NULL,
    model_invocation_id uuid                                                       -- ai.model_invocation (no FK: E2)
);
CREATE INDEX hint_event_attempt_idx ON work.hint_event (attempt_id, requested_at);
CREATE UNIQUE INDEX hint_event_item_level_uq ON work.hint_event (attempt_id, task_item_id, hint_level);

-- A5: no hints on Examiner tasks, and only while the attempt is a draft; hints are never changed afterwards.
CREATE OR REPLACE FUNCTION work.check_hint_event() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN
        RAISE EXCEPTION 'work.hint_event is append-only';
    END IF;
    IF EXISTS (SELECT 1 FROM work.task_attempt a JOIN work.learning_task t ON t.id = a.task_id
               WHERE a.id = NEW.attempt_id AND t.mode = 'EXAMINER') THEN
        RAISE EXCEPTION 'no hints on Examiner tasks (A5)';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM work.task_attempt a WHERE a.id = NEW.attempt_id AND a.status = 'DRAFT') THEN
        RAISE EXCEPTION 'hints only during a draft attempt';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER hint_event_checked
    BEFORE INSERT OR UPDATE OR DELETE ON work.hint_event
    FOR EACH ROW EXECUTE FUNCTION work.check_hint_event();
