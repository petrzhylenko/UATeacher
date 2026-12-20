-- BC3 Curriculum (ARCH-02 §6). Enrollment and competency mapping come with S-03.4 / M6.

CREATE TABLE curriculum.subject (
    id                   uuid PRIMARY KEY,
    code                 text NOT NULL UNIQUE,
    name_uk              text NOT NULL,
    successor_subject_id uuid REFERENCES curriculum.subject (id)
);

CREATE TABLE curriculum.curriculum (
    id           uuid PRIMARY KEY,
    household_id uuid REFERENCES iam.household (id),   -- NULL = shared catalog entry
    name         text NOT NULL,
    framework    text NOT NULL DEFAULT 'NUS' CHECK (framework IN ('NUS')),
    kind         text NOT NULL CHECK (kind IN ('STANDARD_PROGRAM','MODEL_PROGRAM','SUBJECT_PROGRAM')),
    authors      text,
    issuer       text,
    created_at   timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE curriculum.curriculum_version (
    id                         uuid PRIMARY KEY,
    curriculum_id              uuid NOT NULL REFERENCES curriculum.curriculum (id),
    edition_label              text NOT NULL,
    status                     text NOT NULL CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
    source_document_version_id uuid REFERENCES platform.document_version (id),
    activated_at               timestamptz,
    activated_by_parent_id     uuid,
    created_at                 timestamptz NOT NULL DEFAULT now(),
    updated_at                 timestamptz NOT NULL DEFAULT now(),
    version                    int NOT NULL DEFAULT 0,
    UNIQUE (curriculum_id, edition_label)
);

CREATE TABLE curriculum.curriculum_subject (
    id                    uuid PRIMARY KEY,
    curriculum_version_id uuid NOT NULL REFERENCES curriculum.curriculum_version (id),
    subject_id            uuid NOT NULL REFERENCES curriculum.subject (id),
    grade_from            smallint NOT NULL CHECK (grade_from BETWEEN 1 AND 12),
    grade_to              smallint NOT NULL CHECK (grade_to BETWEEN 1 AND 12),
    CHECK (grade_from <= grade_to),
    UNIQUE (curriculum_version_id, subject_id, grade_from)
);

CREATE TABLE curriculum.curriculum_node (
    id                    uuid PRIMARY KEY,
    curriculum_subject_id uuid NOT NULL REFERENCES curriculum.curriculum_subject (id),
    parent_id             uuid REFERENCES curriculum.curriculum_node (id),
    node_type             text NOT NULL CHECK (node_type IN ('SECTION','TOPIC','SUBTOPIC')),
    title                 text NOT NULL,
    ordinal               int  NOT NULL,
    grade                 smallint,
    path                  text NOT NULL,
    source_ref            jsonb
);
CREATE INDEX curriculum_node_subject_idx ON curriculum.curriculum_node (curriculum_subject_id, path);
CREATE UNIQUE INDEX curriculum_node_title_idx ON curriculum.curriculum_node
    (curriculum_subject_id, COALESCE(parent_id, '00000000-0000-0000-0000-000000000000'::uuid), title);

CREATE TABLE curriculum.competency (
    id                         uuid PRIMARY KEY,
    curriculum_subject_id      uuid NOT NULL REFERENCES curriculum.curriculum_subject (id),
    node_id                    uuid NOT NULL REFERENCES curriculum.curriculum_node (id),
    code                       text NOT NULL,
    statement                  text NOT NULL,
    expected_outcomes          jsonb NOT NULL DEFAULT '[]',
    grade                      smallint NOT NULL CHECK (grade BETWEEN 1 AND 12),
    lineage_key                uuid NOT NULL,
    source_document_version_id uuid NOT NULL REFERENCES platform.document_version (id),
    source_page                int  NOT NULL,
    source_quote               text NOT NULL,
    status                     text NOT NULL CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
    created_from_proposal_id   uuid,
    UNIQUE (curriculum_subject_id, code)
);
CREATE INDEX competency_lineage_idx ON curriculum.competency (lineage_key);
CREATE INDEX competency_node_idx ON curriculum.competency (node_id);

CREATE TABLE curriculum.competency_dependency (
    id                    uuid PRIMARY KEY,
    competency_id         uuid NOT NULL REFERENCES curriculum.competency (id),
    prerequisite_id       uuid NOT NULL REFERENCES curriculum.competency (id),
    strength              text NOT NULL CHECK (strength IN ('REQUIRED','RECOMMENDED')),
    origin                text NOT NULL CHECK (origin IN ('PROGRAM_EXPLICIT','AI_PROPOSED_APPROVED','PARENT_MANUAL')),
    approved_by_parent_id uuid,
    created_at            timestamptz NOT NULL DEFAULT now(),
    CHECK (competency_id <> prerequisite_id),
    UNIQUE (competency_id, prerequisite_id)
);

-- Seeded global subject catalog (Q-S2b MVP subjects + successors). Fixed ids so other data can refer to them.
INSERT INTO curriculum.subject (id, code, name_uk) VALUES
    ('0193f000-0000-7000-8000-00000000a101', 'UKR_LANGUAGE', 'Українська мова'),
    ('0193f000-0000-7000-8000-00000000a102', 'MATH', 'Математика'),
    ('0193f000-0000-7000-8000-00000000a103', 'I_EXPLORE_WORLD', 'Я досліджую світ'),
    ('0193f000-0000-7000-8000-00000000a104', 'NATURAL_SCIENCES', 'Природничі науки'),
    ('0193f000-0000-7000-8000-00000000a106', 'UKR_LITERATURE', 'Українська література'),
    ('0193f000-0000-7000-8000-00000000a105', 'LIT_READING', 'Літературне читання');
UPDATE curriculum.subject SET successor_subject_id = '0193f000-0000-7000-8000-00000000a106' WHERE code = 'LIT_READING';
UPDATE curriculum.subject SET successor_subject_id = '0193f000-0000-7000-8000-00000000a104' WHERE code = 'I_EXPLORE_WORLD';
