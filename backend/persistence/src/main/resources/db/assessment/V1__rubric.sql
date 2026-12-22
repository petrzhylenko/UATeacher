-- Rubrics, first cut (ARCH-02 §9): enough for generated tasks to reference a rubric version (S-08.3, D-103).
-- Grade scales, evaluations and error codes come with grading (E-07).
CREATE TABLE assessment.rubric (
    id           uuid PRIMARY KEY,
    household_id uuid REFERENCES iam.household (id),
    subject_id   uuid NOT NULL REFERENCES curriculum.subject (id),
    task_type    text NOT NULL CHECK (task_type IN ('LESSON_EXERCISE','HOMEWORK','REMEDIAL','REVIEW','EXAM','READING')),
    name         text NOT NULL
);
CREATE INDEX rubric_lookup_idx ON assessment.rubric (subject_id, task_type);

CREATE TABLE assessment.rubric_version (                -- immutable once ACTIVE (A2)
    id         uuid PRIMARY KEY,
    rubric_id  uuid NOT NULL REFERENCES assessment.rubric (id),
    version    int  NOT NULL,
    status     text NOT NULL CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
    created_by text NOT NULL CHECK (created_by IN ('SEED','AI_PROPOSED_APPROVED','PARENT')),
    UNIQUE (rubric_id, version)
);

CREATE TABLE assessment.rubric_criterion (
    id                uuid PRIMARY KEY,
    rubric_version_id uuid          NOT NULL REFERENCES assessment.rubric_version (id),
    code              text          NOT NULL,
    name_uk           text          NOT NULL,
    description       text          NOT NULL,
    kind              text          NOT NULL CHECK (kind IN ('RESULT','METHOD','REASONING','INDEPENDENCE','PRESENTATION',
                          'SPELLING','PUNCTUATION','GRAMMAR','READING_ACCURACY','READING_FLUENCY','COMPREHENSION','OTHER')),
    max_points        numeric(5, 2) NOT NULL CHECK (max_points > 0),
    scoring_mode      text          NOT NULL CHECK (scoring_mode IN ('DETERMINISTIC','AI','COMPUTED')),
    pass_min_points   numeric(5, 2),
    ordinal           int           NOT NULL,
    UNIQUE (rubric_version_id, code)
);

-- Seed: one generic lesson-exercise rubric per catalog subject. A single RESULT criterion that sums item points.
CREATE TEMPORARY TABLE seed_rubric ON COMMIT DROP AS
SELECT s.id AS subject_id, gen_random_uuid() AS rubric_id, gen_random_uuid() AS version_id
FROM curriculum.subject s;

INSERT INTO assessment.rubric (id, household_id, subject_id, task_type, name)
SELECT rubric_id, NULL, subject_id, 'LESSON_EXERCISE', 'Вправа до уроку' FROM seed_rubric;

INSERT INTO assessment.rubric_version (id, rubric_id, version, status, created_by)
SELECT version_id, rubric_id, 1, 'ACTIVE', 'SEED' FROM seed_rubric;

INSERT INTO assessment.rubric_criterion
    (id, rubric_version_id, code, name_uk, description, kind, max_points, scoring_mode, pass_min_points, ordinal)
SELECT gen_random_uuid(), version_id, 'RESULT', 'Результат',
       'Частка балів за правильні відповіді на завдання', 'RESULT', 100, 'COMPUTED', NULL, 1
FROM seed_rubric;
