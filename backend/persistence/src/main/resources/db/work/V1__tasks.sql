-- Learning work, first cut (ARCH-02 §10, S-08.1/S-08.2/S-08.3): boards, tasks, items, status history and
-- generation requests. Attempts, responses and hints come with S-08.4.
CREATE TABLE work.subject_board (
    id           uuid PRIMARY KEY,
    household_id uuid        NOT NULL REFERENCES iam.household (id),
    student_id   uuid        NOT NULL REFERENCES profile.student (id),
    subject_id   uuid        NOT NULL REFERENCES curriculum.subject (id),
    status       text        NOT NULL CHECK (status IN ('ACTIVE','READ_ONLY')),
    created_at   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (student_id, subject_id)
);

CREATE TABLE work.learning_task (
    id                   uuid PRIMARY KEY,
    household_id         uuid        NOT NULL REFERENCES iam.household (id),
    board_id             uuid        NOT NULL REFERENCES work.subject_board (id),
    student_id           uuid        NOT NULL REFERENCES profile.student (id),
    enrollment_id        uuid        NOT NULL REFERENCES curriculum.enrollment (id),
    task_type            text        NOT NULL CHECK (task_type IN ('LESSON_EXERCISE','HOMEWORK','REMEDIAL','REVIEW','EXAM','READING')),
    mode                 text        NOT NULL CHECK (mode IN ('TRAINER','EXAMINER')),
    origin               text        NOT NULL CHECK (origin IN ('PLANNER','REMEDIAL','DIAGNOSTIC_FOLLOWUP','PARENT_REQUEST')),
    remedial_for_task_id uuid REFERENCES work.learning_task (id),
    title_uk             text        NOT NULL,
    description_uk       text        NOT NULL,
    instructions_uk      text        NOT NULL,
    learning_objectives  jsonb       NOT NULL DEFAULT '[]',
    difficulty           smallint    NOT NULL CHECK (difficulty BETWEEN 1 AND 5),
    priority             smallint    NOT NULL CHECK (priority BETWEEN 1 AND 5),
    estimated_minutes    int         NOT NULL CHECK (estimated_minutes > 0),
    deadline             timestamptz,
    original_deadline    timestamptz,
    rubric_version_id    uuid        NOT NULL REFERENCES assessment.rubric_version (id),
    completion_criteria  jsonb       NOT NULL,
    status               text        NOT NULL CHECK (status IN ('BACKLOG','TO_DO','IN_PROGRESS','REVIEW','REWORK','DONE','BLOCKED','CANCELLED')),
    blocked_reason       text CHECK (blocked_reason IN ('PREREQUISITE_GAP','REMEDIATION')),
    consecutive_failures int         NOT NULL DEFAULT 0,
    content_frozen_at    timestamptz,                                       -- W6
    generated_ref        text,                                              -- Mongo generated_exercises id
    prompt_version       text,
    model_invocation_ids uuid[]      NOT NULL DEFAULT '{}',
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    version              int         NOT NULL DEFAULT 0,
    CHECK ((status = 'BLOCKED') = (blocked_reason IS NOT NULL))
);
CREATE INDEX learning_task_board_idx ON work.learning_task (board_id, status);
CREATE INDEX learning_task_deadline_idx ON work.learning_task (student_id, deadline)
    WHERE status NOT IN ('DONE','CANCELLED');

CREATE TABLE work.task_competency (
    task_id       uuid    NOT NULL REFERENCES work.learning_task (id),
    competency_id uuid    NOT NULL REFERENCES curriculum.competency (id),
    is_primary    boolean NOT NULL,
    PRIMARY KEY (task_id, competency_id)
);

CREATE TABLE work.task_material (
    task_id     uuid NOT NULL REFERENCES work.learning_task (id),
    material_id uuid NOT NULL REFERENCES content.learning_material (id),
    PRIMARY KEY (task_id, material_id)
);

CREATE TABLE work.task_item (
    id                    uuid PRIMARY KEY,
    task_id               uuid          NOT NULL REFERENCES work.learning_task (id),
    variant_no            int           NOT NULL DEFAULT 1,                 -- W5
    ordinal               int           NOT NULL,
    item_type             text          NOT NULL CHECK (item_type IN ('FREE_TEXT','SINGLE_CHOICE','MULTI_CHOICE','FILL_BLANK',
                              'ORDERING','MATCHING','NUMERIC','DICTATION','VOICE_ANSWER','READ_ALOUD','PHOTO_WORK')),
    prompt                jsonb         NOT NULL,
    prompt_schema_version int           NOT NULL,
    answer_key            jsonb,                                            -- never exposed via the student API
    check_mode            text          NOT NULL CHECK (check_mode IN ('DETERMINISTIC','AI','HYBRID')),
    points                numeric(5, 2) NOT NULL CHECK (points > 0),
    criterion_codes       text[]        NOT NULL DEFAULT '{}',
    source_material_id    uuid REFERENCES content.learning_material (id),
    source_label          text,                                             -- e.g. "Вправа 125"
    UNIQUE (task_id, variant_no, ordinal),
    CHECK (check_mode <> 'DETERMINISTIC' OR answer_key IS NOT NULL)
);

CREATE TABLE work.task_status_history (                                 -- append-only (W1)
    id            uuid PRIMARY KEY,
    task_id       uuid        NOT NULL REFERENCES work.learning_task (id),
    from_status   text,
    to_status     text        NOT NULL,
    actor_type    text        NOT NULL,
    actor_id      text,
    reason        text        NOT NULL,
    attempt_id    uuid,
    evaluation_id uuid,
    details       jsonb       NOT NULL DEFAULT '{}',
    occurred_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX task_status_history_task_idx ON work.task_status_history (task_id, occurred_at);

CREATE OR REPLACE FUNCTION work.reject_history_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'work.task_status_history is append-only';
END $$;
CREATE TRIGGER task_status_history_append_only
    BEFORE UPDATE OR DELETE ON work.task_status_history
    FOR EACH ROW EXECUTE FUNCTION work.reject_history_change();

-- W6: items of a task that left BACKLOG cannot change.
CREATE OR REPLACE FUNCTION work.reject_frozen_item_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM work.learning_task t
               WHERE t.id = COALESCE(NEW.task_id, OLD.task_id) AND t.content_frozen_at IS NOT NULL) THEN
        RAISE EXCEPTION 'task content is frozen (W6)';
    END IF;
    RETURN COALESCE(NEW, OLD);
END $$;
CREATE TRIGGER task_item_frozen
    BEFORE INSERT OR UPDATE OR DELETE ON work.task_item
    FOR EACH ROW EXECUTE FUNCTION work.reject_frozen_item_change();

-- A requestTasks command (P8): one generation job; the request row is the job's durable state (D-103).
CREATE TABLE work.task_generation_request (
    id                 uuid PRIMARY KEY,
    household_id       uuid        NOT NULL REFERENCES iam.household (id),
    student_id         uuid        NOT NULL REFERENCES profile.student (id),
    enrollment_id      uuid        NOT NULL REFERENCES curriculum.enrollment (id),
    lesson_material_id uuid        NOT NULL REFERENCES content.learning_material (id),
    task_type          text        NOT NULL,
    origin             text        NOT NULL,
    difficulty         smallint    NOT NULL CHECK (difficulty BETWEEN 1 AND 5),
    requested_by       jsonb       NOT NULL,                                -- Actor (X4)
    status             text        NOT NULL CHECK (status IN ('QUEUED','RUNNING','SUCCEEDED','FAILED')),
    error_code         text,
    task_id            uuid REFERENCES work.learning_task (id),
    created_at         timestamptz NOT NULL DEFAULT now(),
    finished_at        timestamptz,
    version            int         NOT NULL DEFAULT 0
);
CREATE INDEX task_generation_request_student_idx ON work.task_generation_request (student_id, created_at DESC);
