-- Planner v1, first cut (ARCH-01 §9, ARCH-02 §12, E-15, D-108): plan runs and schedule items.
-- learning_plan(_item) and academic_calendar come with the calendar (S-15.1).

CREATE TABLE planning.plan_run (
    id                uuid PRIMARY KEY,
    household_id      uuid        NOT NULL REFERENCES iam.household (id),
    student_id        uuid        NOT NULL REFERENCES profile.student (id),
    trigger           text        NOT NULL CHECK (trigger IN ('MASTERY_CHANGED','GAP_DETECTED','COMPETENCY_DECAYING',
                                      'TASK_CREATED','TASK_STATUS_CHANGED','PARENT_COMMAND','NIGHTLY')),
    trigger_ref       uuid,
    inputs_hash       char(64)    NOT NULL,
    algorithm_version text        NOT NULL,
    horizon_from      timestamptz NOT NULL,
    horizon_to        timestamptz NOT NULL,
    status            text        NOT NULL CHECK (status IN ('RUNNING','COMPLETED','FAILED')),
    summary           jsonb       NOT NULL DEFAULT '{}',
    ai_explanation_uk text,
    started_at        timestamptz NOT NULL,
    finished_at       timestamptz,
    CHECK (horizon_to > horizon_from)
);
CREATE INDEX plan_run_inputs_idx ON planning.plan_run (student_id, inputs_hash);       -- P3
CREATE INDEX plan_run_student_idx ON planning.plan_run (student_id, started_at DESC);

CREATE TABLE planning.schedule_item (
    id                     uuid PRIMARY KEY,
    household_id           uuid        NOT NULL REFERENCES iam.household (id),
    student_id             uuid        NOT NULL REFERENCES profile.student (id),
    item_type              text        NOT NULL CHECK (item_type IN ('LESSON','TASK_WORK','ASSESSMENT','READING','REVIEW','BREAK')),
    subject_id             uuid REFERENCES curriculum.subject (id),
    task_id                uuid REFERENCES work.learning_task (id),
    competency_id          uuid REFERENCES curriculum.competency (id),
    starts_at              timestamptz NOT NULL,
    ends_at                timestamptz NOT NULL,
    status                 text        NOT NULL CHECK (status IN ('PLANNED','IN_PROGRESS','COMPLETED','MISSED','RESCHEDULED','CANCELLED')),
    rescheduled_from_id    uuid REFERENCES planning.schedule_item (id),
    created_by_plan_run_id uuid        NOT NULL REFERENCES planning.plan_run (id),
    locked_by_parent       boolean     NOT NULL DEFAULT false,
    actual_started_at      timestamptz,
    actual_ended_at        timestamptz,
    actual_active_seconds  int,
    CHECK (ends_at > starts_at),
    CHECK (item_type <> 'TASK_WORK' OR task_id IS NOT NULL)
);
CREATE INDEX schedule_item_student_idx ON planning.schedule_item (student_id, starts_at);
CREATE INDEX schedule_item_task_idx ON planning.schedule_item (task_id);
-- No overlapping active items is guaranteed by the allocator (property-tested) and by one run per student at a
-- time (advisory lock); the btree_gist EXCLUDE of ARCH-02 §12 needs an extension and is left for later.

-- P2: an item whose time has passed keeps its times, type and links; only its status and actuals move on
CREATE OR REPLACE FUNCTION planning.schedule_item_past_frozen() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'schedule items are never deleted (P2)';
    END IF;
    IF (NEW.starts_at, NEW.ends_at, NEW.item_type, NEW.task_id, NEW.subject_id, NEW.competency_id,
        NEW.created_by_plan_run_id, NEW.rescheduled_from_id)
       IS DISTINCT FROM
       (OLD.starts_at, OLD.ends_at, OLD.item_type, OLD.task_id, OLD.subject_id, OLD.competency_id,
        OLD.created_by_plan_run_id, OLD.rescheduled_from_id) THEN
        RAISE EXCEPTION 'a schedule item is never rewritten (P2): only its status and actuals change';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER schedule_item_past_frozen
    BEFORE UPDATE OR DELETE ON planning.schedule_item
    FOR EACH ROW EXECUTE FUNCTION planning.schedule_item_past_frozen();
