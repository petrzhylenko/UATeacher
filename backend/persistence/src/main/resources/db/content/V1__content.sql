-- BC4 Content (ARCH-02 §7): extraction runs, proposals under review, learning materials.
-- The document registry itself (platform.document, platform.document_version) is a platform table (D-79).

CREATE TABLE content.extraction_run (
    id                  uuid PRIMARY KEY,
    household_id        uuid        NOT NULL REFERENCES iam.household (id),
    document_version_id uuid        NOT NULL REFERENCES platform.document_version (id),
    kind                text        NOT NULL CHECK (kind IN ('PROGRAM','TEXTBOOK')),
    prompt_version      text        NOT NULL,
    status              text        NOT NULL CHECK (status IN ('RUNNING','SUCCEEDED','FAILED')),
    chunks_total        int         NOT NULL DEFAULT 0,
    chunks_done         int         NOT NULL DEFAULT 0,
    chunks_failed       int         NOT NULL DEFAULT 0,
    proposals_created   int         NOT NULL DEFAULT 0,
    error_code          text,
    started_at          timestamptz NOT NULL DEFAULT now(),
    finished_at         timestamptz
);
CREATE INDEX extraction_run_version_idx ON content.extraction_run (document_version_id, started_at DESC);

CREATE TABLE content.proposal (
    id                  uuid PRIMARY KEY,
    household_id        uuid        NOT NULL REFERENCES iam.household (id),
    document_version_id uuid        NOT NULL REFERENCES platform.document_version (id),
    extraction_run_id   uuid        NOT NULL REFERENCES content.extraction_run (id),
    proposal_type       text        NOT NULL CHECK (proposal_type IN ('COMPETENCY','LEARNING_MATERIAL')),
    ordinal             int         NOT NULL,
    status              text        NOT NULL CHECK (status IN ('PENDING','APPROVED','EDITED','REJECTED','APPLIED')),
    payload             jsonb       NOT NULL,
    edited_payload      jsonb,
    source_page         int         NOT NULL,
    source_quote        text        NOT NULL,
    quote_verified      boolean     NOT NULL,
    confidence          numeric(4, 3),
    issues              jsonb       NOT NULL DEFAULT '[]',
    model_invocation_id uuid,
    applied_entity_id   uuid,
    decided_by_parent_id uuid,
    decided_at          timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now(),
    version             int         NOT NULL DEFAULT 0
);
CREATE INDEX proposal_version_idx ON content.proposal (document_version_id, status, ordinal);

CREATE TABLE content.learning_material (
    id                       uuid PRIMARY KEY,
    household_id             uuid        NOT NULL REFERENCES iam.household (id),
    document_version_id      uuid        NOT NULL REFERENCES platform.document_version (id),
    subject_id               uuid REFERENCES curriculum.subject (id),
    grade                    smallint CHECK (grade BETWEEN 1 AND 12),
    parent_material_id       uuid REFERENCES content.learning_material (id),
    kind                     text        NOT NULL CHECK (kind IN ('LESSON','THEORY','EXERCISE','READING_TEXT')),
    title                    text        NOT NULL,
    label                    text,
    ordinal                  int         NOT NULL,
    first_page               int         NOT NULL,
    last_page                int         NOT NULL,
    text_content             text        NOT NULL,
    summary                  text,
    status                   text        NOT NULL CHECK (status IN ('ACTIVE','RETIRED')),
    created_from_proposal_id uuid REFERENCES content.proposal (id),
    created_at               timestamptz NOT NULL DEFAULT now(),
    CHECK (first_page <= last_page)
);
CREATE INDEX learning_material_lookup_idx ON content.learning_material (household_id, subject_id, grade, status);
CREATE INDEX learning_material_version_idx ON content.learning_material (document_version_id, ordinal);
CREATE INDEX learning_material_parent_idx ON content.learning_material (parent_material_id, ordinal);

CREATE TABLE content.material_competency (
    material_id   uuid NOT NULL REFERENCES content.learning_material (id),
    competency_id uuid NOT NULL REFERENCES curriculum.competency (id),
    PRIMARY KEY (material_id, competency_id)
);
CREATE INDEX material_competency_competency_idx ON content.material_competency (competency_id);
