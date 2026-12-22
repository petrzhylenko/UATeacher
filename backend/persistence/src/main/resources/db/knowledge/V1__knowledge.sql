-- Knowledge, first cut (E-06, ARCH-02 §8, D-106): evidence, mastery algorithm config, projection, knowledge map.
-- Gating overrides (S-06.5) come later.

CREATE TABLE knowledge.mastery_algorithm (
    version      text PRIMARY KEY,
    parameters   jsonb NOT NULL,
    status       text  NOT NULL CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
    activated_at timestamptz
);
CREATE UNIQUE INDEX mastery_algorithm_one_active_uq ON knowledge.mastery_algorithm (status) WHERE status = 'ACTIVE';

-- ARCH-01 §5.2, initial proposal; calibrate during the pilot (a new version triggers a full rebuild, K4).
INSERT INTO knowledge.mastery_algorithm (version, parameters, status, activated_at) VALUES ('v1', '{
  "sourceWeights": {"EXAM_EVALUATION": 1.5, "TASK_EVALUATION": 1.0, "DIAGNOSTIC": 1.0, "READING": 1.0, "SELF_REPORT": 0.0},
  "difficultyWeights": {"1": 0.6, "2": 0.8, "3": 1.0, "4": 1.15, "5": 1.3},
  "halfLifeStartDays": 14, "halfLifeGrowth": 1.6, "halfLifeMaxDays": 180,
  "successQ": 0.8, "failureQ": 0.5, "confidenceDivisor": 3,
  "gapConfidence": 0.4, "gapScore": 0.5,
  "developingScore": 0.7, "developingConfidence": 0.4,
  "proficientScore": 0.7, "proficientConfidence": 0.5,
  "masteredScore": 0.85, "masteredConfidence": 0.7,
  "masteredMinSuccesses": 5, "masteredMinSuccessDays": 3, "masteredMinExerciseTypes": 2,
  "examPassScore": 0.71, "decayRetention": 0.5, "zone": "Europe/Kyiv"
}', 'ACTIVE', now());

CREATE TABLE knowledge.competency_evidence (            -- append-only; only status/revoked_* change (K1)
    id                         uuid PRIMARY KEY,
    household_id               uuid          NOT NULL REFERENCES iam.household (id),
    student_id                 uuid          NOT NULL REFERENCES profile.student (id),
    competency_id              uuid          NOT NULL REFERENCES curriculum.competency (id),
    source_type                text          NOT NULL CHECK (source_type IN ('TASK_EVALUATION','EXAM_EVALUATION','DIAGNOSTIC','READING','SELF_REPORT')),
    source_id                  uuid          NOT NULL,
    score                      numeric(4, 3) NOT NULL CHECK (score BETWEEN 0 AND 1),
    difficulty                 smallint      NOT NULL CHECK (difficulty BETWEEN 1 AND 5),
    independence               numeric(4, 3) NOT NULL CHECK (independence BETWEEN 0 AND 1),
    exercise_type              text          NOT NULL,
    demonstrates_understanding boolean       NOT NULL,
    weight_override            numeric(4, 3),
    observed_at                timestamptz   NOT NULL,
    inputs_version             text          NOT NULL,
    status                     text          NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','REVOKED')),
    revoked_at                 timestamptz,
    revoked_reason             text,
    revoked_by_source_id       uuid,
    created_at                 timestamptz   NOT NULL DEFAULT now(),
    UNIQUE (source_type, source_id, competency_id)                          -- idempotent consumption
);
CREATE INDEX competency_evidence_active_idx ON knowledge.competency_evidence (student_id, competency_id, observed_at)
    WHERE status = 'ACTIVE';
CREATE INDEX competency_evidence_source_idx ON knowledge.competency_evidence (source_id);

CREATE OR REPLACE FUNCTION knowledge.evidence_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'competency evidence is append-only (K1)';
    END IF;
    IF (NEW.id, NEW.household_id, NEW.student_id, NEW.competency_id, NEW.source_type, NEW.source_id, NEW.score,
        NEW.difficulty, NEW.independence, NEW.exercise_type, NEW.demonstrates_understanding, NEW.weight_override,
        NEW.observed_at, NEW.inputs_version, NEW.created_at)
       IS DISTINCT FROM
       (OLD.id, OLD.household_id, OLD.student_id, OLD.competency_id, OLD.source_type, OLD.source_id, OLD.score,
        OLD.difficulty, OLD.independence, OLD.exercise_type, OLD.demonstrates_understanding, OLD.weight_override,
        OLD.observed_at, OLD.inputs_version, OLD.created_at)
       OR (OLD.status = 'REVOKED') THEN
        RAISE EXCEPTION 'competency evidence is append-only (K1): only an ACTIVE row may be revoked';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER competency_evidence_append_only
    BEFORE UPDATE OR DELETE ON knowledge.competency_evidence
    FOR EACH ROW EXECUTE FUNCTION knowledge.evidence_append_only();

CREATE TABLE knowledge.student_competency (             -- projection; written only by the calculator (K2)
    student_id              uuid          NOT NULL REFERENCES profile.student (id),
    competency_id           uuid          NOT NULL REFERENCES curriculum.competency (id),
    household_id            uuid          NOT NULL REFERENCES iam.household (id),
    level                   text          NOT NULL CHECK (level IN ('NOT_ASSESSED','GAP','DEVELOPING','PROFICIENT','MASTERED')),
    decaying                boolean       NOT NULL DEFAULT false,
    mastery_score           numeric(4, 3),
    confidence              numeric(4, 3),
    retention               numeric(4, 3),
    half_life_days          numeric(6, 2),
    success_count           int           NOT NULL DEFAULT 0,
    distinct_success_days   int           NOT NULL DEFAULT 0,
    distinct_exercise_types int           NOT NULL DEFAULT 0,
    reasons                 jsonb         NOT NULL DEFAULT '[]',               -- D-106: why not the next level
    last_evidence_at        timestamptz,
    last_assessed_at        timestamptz,
    next_review_due         timestamptz,
    algorithm_version       text          NOT NULL REFERENCES knowledge.mastery_algorithm (version),
    updated_at              timestamptz   NOT NULL,
    PRIMARY KEY (student_id, competency_id)
);
CREATE INDEX student_competency_level_idx ON knowledge.student_competency (student_id, level);
CREATE INDEX student_competency_review_idx ON knowledge.student_competency (next_review_due);

CREATE TABLE knowledge.student_competency_history (     -- append-only snapshot on every level change / rebuild
    id                uuid PRIMARY KEY,
    student_id        uuid          NOT NULL,
    competency_id     uuid          NOT NULL,
    level             text          NOT NULL,
    mastery_score     numeric(4, 3),
    confidence        numeric(4, 3),
    decaying          boolean       NOT NULL,
    algorithm_version text          NOT NULL,
    cause             text          NOT NULL CHECK (cause IN ('EVIDENCE','DECAY_JOB','REBUILD','REVOCATION')),
    cause_evidence_id uuid,
    recorded_at       timestamptz   NOT NULL
);
CREATE INDEX student_competency_history_idx ON knowledge.student_competency_history (student_id, competency_id, recorded_at);
CREATE OR REPLACE FUNCTION knowledge.history_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'student_competency_history is append-only';
END $$;
CREATE TRIGGER student_competency_history_append_only
    BEFORE UPDATE OR DELETE ON knowledge.student_competency_history
    FOR EACH ROW EXECUTE FUNCTION knowledge.history_append_only();

-- Knowledge map read model (ARCH-02 §8): every ACTIVE competency of the curriculum subjects a student is enrolled in,
-- with the projection where there is one. The one sanctioned cross-schema read for reporting.
CREATE VIEW knowledge.v_knowledge_map AS
SELECT e.household_id,
       e.student_id,
       e.id                                         AS enrollment_id,
       e.subject_id,
       s.name_uk                                    AS subject_name,
       c.id                                         AS competency_id,
       c.code,
       c.statement,
       c.grade,
       n.id                                         AS node_id,
       n.title                                      AS node_title,
       n.path                                       AS node_path,
       COALESCE(sc.level, 'NOT_ASSESSED')           AS level,
       COALESCE(sc.decaying, false)                 AS decaying,
       sc.mastery_score,
       sc.confidence,
       sc.last_evidence_at
FROM curriculum.enrollment e
JOIN curriculum.subject s ON s.id = e.subject_id
JOIN curriculum.competency c ON c.curriculum_subject_id = e.curriculum_subject_id AND c.status = 'ACTIVE'
JOIN curriculum.curriculum_node n ON n.id = c.node_id
LEFT JOIN knowledge.student_competency sc ON sc.student_id = e.student_id AND sc.competency_id = c.id
WHERE e.curriculum_subject_id IS NOT NULL;
