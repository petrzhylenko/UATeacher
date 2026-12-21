-- Enrollment of a student in a subject (ARCH-02 §6). PENDING_CURRICULUM: no active curriculum chosen yet (D-72).
CREATE TABLE curriculum.enrollment (
    id                    uuid PRIMARY KEY,
    household_id          uuid        NOT NULL REFERENCES iam.household (id),
    student_id            uuid        NOT NULL REFERENCES profile.student (id),
    curriculum_subject_id uuid REFERENCES curriculum.curriculum_subject (id),
    subject_id            uuid        NOT NULL REFERENCES curriculum.subject (id),
    grade                 smallint    NOT NULL CHECK (grade BETWEEN 1 AND 12),
    academic_year         text        NOT NULL CHECK (academic_year ~ '^[0-9]{4}/[0-9]{4}$'),
    status                text        NOT NULL CHECK (status IN ('PENDING_CURRICULUM','ACTIVE','PAUSED','COMPLETED')),
    textbook_document_id  uuid REFERENCES platform.document (id),
    selected_by_parent_id uuid        NOT NULL REFERENCES iam.parent (id),
    started_on            date        NOT NULL,
    ended_on              date,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    version               int         NOT NULL DEFAULT 0,
    CHECK (status = 'PENDING_CURRICULUM' OR curriculum_subject_id IS NOT NULL)
);
CREATE UNIQUE INDEX enrollment_open_uq ON curriculum.enrollment (student_id, subject_id)
    WHERE status IN ('PENDING_CURRICULUM','ACTIVE');                      -- C2
