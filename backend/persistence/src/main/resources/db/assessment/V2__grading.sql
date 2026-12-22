-- Grading, first cut (E-07, ARCH-02 §9, D-105): grade scale, error taxonomy, evaluations of task attempts.
-- Diagnostics (S-07.6) and parent re-evaluation requests (S-07.5) come later.

CREATE TABLE assessment.grade_scale (
    id   uuid PRIMARY KEY,
    code text NOT NULL UNIQUE,
    name text NOT NULL
);
CREATE TABLE assessment.grade_scale_version (            -- immutable once ACTIVE (A2)
    id                     uuid PRIMARY KEY,
    grade_scale_id         uuid          NOT NULL REFERENCES assessment.grade_scale (id),
    version                int           NOT NULL,
    status                 text          NOT NULL CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
    pass_threshold_default numeric(5, 2) NOT NULL,
    UNIQUE (grade_scale_id, version)
);
CREATE UNIQUE INDEX grade_scale_version_one_active_uq ON assessment.grade_scale_version (grade_scale_id)
    WHERE status = 'ACTIVE';
CREATE TABLE assessment.grade_scale_band (
    grade_scale_version_id uuid          NOT NULL REFERENCES assessment.grade_scale_version (id),
    grade                  smallint      NOT NULL CHECK (grade BETWEEN 1 AND 12),
    min_score              numeric(5, 2) NOT NULL,
    max_score              numeric(5, 2) NOT NULL,
    level_label            text          NOT NULL,
    PRIMARY KEY (grade_scale_version_id, grade),
    CHECK (min_score <= max_score)
);

-- ARCH-01 §6.5, pass threshold 71 (OQ-1). A score belongs to the band with min_score <= score < next min_score.
INSERT INTO assessment.grade_scale (id, code, name)
VALUES ('0193f000-0000-7000-8000-00000000b001', 'UA_12', '12-бальна шкала');
INSERT INTO assessment.grade_scale_version (id, grade_scale_id, version, status, pass_threshold_default)
VALUES ('0193f000-0000-7000-8000-00000000b011', '0193f000-0000-7000-8000-00000000b001', 1, 'ACTIVE', 71);
INSERT INTO assessment.grade_scale_band (grade_scale_version_id, grade, min_score, max_score, level_label)
SELECT '0193f000-0000-7000-8000-00000000b011', g, lo, hi, lvl
FROM (VALUES (1, 0, 14.99, 'початковий'), (2, 15, 24.99, 'початковий'), (3, 25, 34.99, 'початковий'),
             (4, 35, 44.99, 'середній'), (5, 45, 54.99, 'середній'), (6, 55, 62.99, 'середній'),
             (7, 63, 70.99, 'достатній'), (8, 71, 78.99, 'достатній'), (9, 79, 85.99, 'достатній'),
             (10, 86, 91.99, 'високий'), (11, 92, 96.99, 'високий'), (12, 97, 100, 'високий')) AS b(g, lo, hi, lvl);

-- Error taxonomy. GEN.* codes apply to every subject (subject_id NULL, D-105).
CREATE TABLE assessment.error_code (
    code        text PRIMARY KEY,
    subject_id  uuid REFERENCES curriculum.subject (id),
    category    text NOT NULL,
    name_uk     text NOT NULL,
    description text,
    status      text NOT NULL CHECK (status IN ('ACTIVE','PROPOSED','RETIRED'))
);
INSERT INTO assessment.error_code (code, subject_id, category, name_uk, status) VALUES
    ('GEN.CONTENT',    NULL, 'CONTENT',  'Відповідь не відповідає завданню або містить хибне твердження', 'ACTIVE'),
    ('GEN.INCOMPLETE', NULL, 'CONTENT',  'Неповна відповідь (пропущено частину завдання)', 'ACTIVE'),
    ('GEN.OTHER',      NULL, 'OTHER',    'Інше', 'ACTIVE'),
    ('UKR.SPELLING',    '0193f000-0000-7000-8000-00000000a101', 'ORTHOGRAPHY', 'Орфографічна помилка', 'ACTIVE'),
    ('UKR.PUNCTUATION', '0193f000-0000-7000-8000-00000000a101', 'PUNCTUATION', 'Пунктуаційна помилка', 'ACTIVE'),
    ('UKR.GRAMMAR',     '0193f000-0000-7000-8000-00000000a101', 'GRAMMAR', 'Граматична помилка (узгодження, форма слова)', 'ACTIVE'),
    ('UKR.VOCABULARY',  '0193f000-0000-7000-8000-00000000a101', 'VOCABULARY', 'Лексична помилка (невдале або неправильне слово)', 'ACTIVE'),
    ('UKR.TERMINOLOGY', '0193f000-0000-7000-8000-00000000a101', 'TERMINOLOGY', 'Неправильний мовознавчий термін', 'ACTIVE'),
    ('UKR.SENTENCE',    '0193f000-0000-7000-8000-00000000a101', 'SYNTAX', 'Порушена будова речення', 'ACTIVE'),
    ('MATH.CALCULATION', '0193f000-0000-7000-8000-00000000a102', 'ARITHMETIC', 'Помилка в обчисленні', 'ACTIVE'),
    ('MATH.UNITS',       '0193f000-0000-7000-8000-00000000a102', 'MEASUREMENT', 'Помилка в одиницях вимірювання', 'ACTIVE'),
    ('MATH.METHOD',      '0193f000-0000-7000-8000-00000000a102', 'METHOD', 'Хибний спосіб розв''язання', 'ACTIVE');

CREATE TABLE assessment.evaluation (
    id                      uuid PRIMARY KEY,
    household_id            uuid          NOT NULL REFERENCES iam.household (id),
    student_id              uuid          NOT NULL,
    subject_kind            text          NOT NULL CHECK (subject_kind IN ('TASK_ATTEMPT')),   -- DIAGNOSTIC_ITEM with S-07.6
    task_attempt_id         uuid          NOT NULL,                                       -- work.task_attempt (no FK: work migrates after assessment and references it)
    kind                    text          NOT NULL CHECK (kind IN ('PRIMARY','AUTO_RECHECK','PARENT_REQUESTED')),
    status                  text          NOT NULL CHECK (status IN ('PENDING','COMPLETED','INCONCLUSIVE','FAILED_TECHNICAL','SUPERSEDED')),
    rubric_version_id       uuid          NOT NULL REFERENCES assessment.rubric_version (id),
    grade_scale_version_id  uuid          NOT NULL REFERENCES assessment.grade_scale_version (id),
    total_score             numeric(5, 2) CHECK (total_score BETWEEN 0 AND 100),         -- computed by code (A1)
    grade12                 smallint      CHECK (grade12 BETWEEN 1 AND 12),
    outcome                 text          CHECK (outcome IN ('PASS','FAIL')),
    confidence              numeric(4, 3),
    sample_count            smallint      NOT NULL DEFAULT 1,
    sample_spread           numeric(5, 2),
    rechecked               boolean       NOT NULL DEFAULT false,                         -- D-105: recheck in the same row
    explanation_uk          text,
    recommended_next_action text          CHECK (recommended_next_action IN ('NONE','REWORK','REMEDIAL','ADVANCE','REASSESS')),
    evidence                jsonb         NOT NULL DEFAULT '[]',                         -- [{itemId, quote, criterionCode}]
    item_results            jsonb         NOT NULL DEFAULT '[]',                         -- D-105: [{itemId, points, maxPoints, source}]
    demonstrates_understanding boolean,
    failure_code            text,                                                       -- INVALID_OUTPUT, AI_UNAVAILABLE, ...
    prompt_version          text,
    model_invocation_ids    uuid[]        NOT NULL DEFAULT '{}',
    raw_analysis_ref        text,
    supersedes_id           uuid REFERENCES assessment.evaluation (id),
    started_at              timestamptz   NOT NULL,
    completed_at            timestamptz,
    version                 int           NOT NULL DEFAULT 0,
    CHECK (status <> 'COMPLETED' OR (total_score IS NOT NULL AND grade12 IS NOT NULL AND outcome IS NOT NULL
                                     AND explanation_uk IS NOT NULL AND confidence IS NOT NULL))  -- A3
);
CREATE UNIQUE INDEX evaluation_one_effective_uq ON assessment.evaluation (task_attempt_id) WHERE status = 'COMPLETED';
CREATE UNIQUE INDEX evaluation_one_pending_uq ON assessment.evaluation (task_attempt_id) WHERE status = 'PENDING';
CREATE INDEX evaluation_student_idx ON assessment.evaluation (student_id, started_at);

CREATE TABLE assessment.evaluation_criterion_score (
    evaluation_id    uuid          NOT NULL REFERENCES assessment.evaluation (id),
    criterion_id     uuid          NOT NULL REFERENCES assessment.rubric_criterion (id),
    points           numeric(5, 2) NOT NULL,
    max_points       numeric(5, 2) NOT NULL,
    source           text          NOT NULL CHECK (source IN ('DETERMINISTIC','AI','COMPUTED')),
    justification_uk text,
    PRIMARY KEY (evaluation_id, criterion_id),
    CHECK (points BETWEEN 0 AND max_points)
);

CREATE TABLE assessment.evaluation_error (
    id                uuid PRIMARY KEY,
    evaluation_id     uuid NOT NULL REFERENCES assessment.evaluation (id),
    error_code        text NOT NULL REFERENCES assessment.error_code (code),
    task_item_id      uuid,                                                -- work.task_item (no FK, as above)
    other_description text,
    quote             text,
    correction        text,
    explanation_uk    text,
    severity          text NOT NULL CHECK (severity IN ('MINOR','MAJOR','CRITICAL')),
    competency_id     uuid REFERENCES curriculum.competency (id)
);
CREATE INDEX evaluation_error_code_idx ON assessment.evaluation_error (error_code);
CREATE INDEX evaluation_error_evaluation_idx ON assessment.evaluation_error (evaluation_id);
