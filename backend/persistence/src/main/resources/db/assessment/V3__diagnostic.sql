-- S-07.6 Diagnostic assessment (ARCH-01 §6.3, ARCH-02 §9, D-109).

CREATE TABLE assessment.diagnostic_session (
    id                          uuid PRIMARY KEY,
    household_id                uuid        NOT NULL REFERENCES iam.household (id),
    student_id                  uuid        NOT NULL,
    enrollment_id               uuid        NOT NULL REFERENCES curriculum.enrollment (id),
    status                      text        NOT NULL CHECK (status IN ('IN_PROGRESS','COMPLETED','ABANDONED')),
    item_budget                 int         NOT NULL CHECK (item_budget BETWEEN 1 AND 60),
    selection_algorithm_version text        NOT NULL,
    preferred_node_ids          uuid[]      NOT NULL DEFAULT '{}',  -- the student's self-report: topics done recently (weight 0)
    self_reported_at            timestamptz,                         -- null until the student answered or skipped it
    generating_since            timestamptz,                         -- the next item is being written
    failure_code                text,                                -- the last item generation failed (the student may retry)
    started_at                  timestamptz NOT NULL,
    completed_at                timestamptz,
    version                     int         NOT NULL DEFAULT 0,
    CHECK (status <> 'COMPLETED' OR completed_at IS NOT NULL)
);
CREATE UNIQUE INDEX diagnostic_session_one_open_uq ON assessment.diagnostic_session (enrollment_id) WHERE status = 'IN_PROGRESS';
CREATE INDEX diagnostic_session_student_idx ON assessment.diagnostic_session (student_id, started_at);

CREATE TABLE assessment.diagnostic_item (
    id               uuid PRIMARY KEY,
    session_id       uuid          NOT NULL REFERENCES assessment.diagnostic_session (id),
    ordinal          int           NOT NULL,
    competency_id    uuid          NOT NULL REFERENCES curriculum.competency (id),
    difficulty       smallint      NOT NULL CHECK (difficulty BETWEEN 1 AND 5),
    item_type        text          NOT NULL CHECK (item_type IN ('SINGLE_CHOICE','MULTI_CHOICE','FILL_BLANK','NUMERIC','ORDERING')),
    prompt           jsonb         NOT NULL,
    answer_key       jsonb         NOT NULL,                         -- first cut: key-checked items only
    check_mode       text          NOT NULL CHECK (check_mode = 'DETERMINISTIC'),
    points           numeric(5, 2) NOT NULL CHECK (points > 0),
    response         jsonb,
    passed           boolean,
    generated_ref    text,                                           -- Mongo generated_exercises._id
    selection_reason text          NOT NULL CHECK (selection_reason IN ('START','DOWN_ON_FAIL','UP_ON_PASS','CONFIRM')),
    created_at       timestamptz   NOT NULL,
    answered_at      timestamptz,
    UNIQUE (session_id, ordinal),
    CHECK ((answered_at IS NULL) = (passed IS NULL))
);
CREATE UNIQUE INDEX diagnostic_item_one_open_uq ON assessment.diagnostic_item (session_id) WHERE answered_at IS NULL;

-- An evaluation now grades a task attempt or a diagnostic item (ARCH-02 §9).
ALTER TABLE assessment.evaluation DROP CONSTRAINT evaluation_subject_kind_check;
ALTER TABLE assessment.evaluation
    ADD CONSTRAINT evaluation_subject_kind_check CHECK (subject_kind IN ('TASK_ATTEMPT','DIAGNOSTIC_ITEM')),
    ALTER COLUMN task_attempt_id DROP NOT NULL,
    ADD COLUMN diagnostic_item_id uuid REFERENCES assessment.diagnostic_item (id),
    ADD CONSTRAINT evaluation_one_subject_check CHECK (num_nonnulls(task_attempt_id, diagnostic_item_id) = 1
        AND (subject_kind = 'TASK_ATTEMPT') = (task_attempt_id IS NOT NULL));
CREATE UNIQUE INDEX evaluation_one_effective_item_uq ON assessment.evaluation (diagnostic_item_id) WHERE status = 'COMPLETED';
