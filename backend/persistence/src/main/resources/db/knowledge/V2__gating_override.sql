-- Gating overrides (ARCH-01 §5.3, ARCH-02 §8, S-06.5, D-107): the parent lets a student start work on a competency
-- despite an unmet REQUIRED prerequisite. Access only; never mastery (K3).
CREATE TABLE knowledge.gating_override (
    id                             uuid PRIMARY KEY,
    household_id                   uuid        NOT NULL REFERENCES iam.household (id),
    student_id                     uuid        NOT NULL REFERENCES profile.student (id),
    competency_id                  uuid        NOT NULL REFERENCES curriculum.competency (id),
    granted_by_parent_id           uuid        NOT NULL REFERENCES iam.parent (id),
    reason                         text        NOT NULL CHECK (length(btrim(reason)) BETWEEN 1 AND 500),
    valid_from                     timestamptz NOT NULL,
    valid_to                       timestamptz,
    revoked_at                     timestamptz,
    revoked_by_parent_id           uuid REFERENCES iam.parent (id),
    created_from_parent_command_id uuid,
    CHECK (valid_to IS NULL OR valid_to > valid_from),
    CHECK ((revoked_at IS NULL) = (revoked_by_parent_id IS NULL))
);
-- at most one unrevoked override per student and competency
CREATE UNIQUE INDEX gating_override_open_uq ON knowledge.gating_override (student_id, competency_id)
    WHERE revoked_at IS NULL;
CREATE INDEX gating_override_student_idx ON knowledge.gating_override (student_id);
