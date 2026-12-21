-- Student and onboarding (ARCH-02 §5, ARCH-11 §5.1). The student is created only when the onboarding run completes.
CREATE TABLE profile.student (
    id              uuid PRIMARY KEY,
    household_id    uuid        NOT NULL REFERENCES iam.household (id),
    user_account_id uuid UNIQUE REFERENCES iam.user_account (id),
    first_name      text        NOT NULL,
    last_name       text,
    birth_date      date,
    current_grade   smallint    NOT NULL CHECK (current_grade BETWEEN 2 AND 12),
    linux_username  text,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         int         NOT NULL DEFAULT 0
);
CREATE INDEX student_household_idx ON profile.student (household_id);

CREATE TABLE profile.student_profile (
    student_id             uuid PRIMARY KEY REFERENCES profile.student (id),
    daily_learning_cap_min int         NOT NULL DEFAULT 180 CHECK (daily_learning_cap_min BETWEEN 15 AND 360),
    subject_caps           jsonb       NOT NULL DEFAULT '{}',
    preferences            jsonb       NOT NULL DEFAULT '{}',
    updated_at             timestamptz NOT NULL DEFAULT now(),
    version                int         NOT NULL DEFAULT 0
);

CREATE TABLE profile.availability_window (
    id         uuid PRIMARY KEY,
    student_id uuid     NOT NULL REFERENCES profile.student (id),
    weekday    smallint NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    start_time time     NOT NULL,
    end_time   time     NOT NULL,
    kind       text     NOT NULL CHECK (kind IN ('LEARNING_AVAILABLE','UNAVAILABLE')),
    valid_from date,
    valid_to   date,
    CHECK (end_time > start_time)
);
CREATE INDEX availability_window_student_idx ON profile.availability_window (student_id, weekday);

CREATE TABLE profile.consent (
    id                   uuid PRIMARY KEY,
    student_id           uuid        NOT NULL REFERENCES profile.student (id),
    granted_by_parent_id uuid        NOT NULL REFERENCES iam.parent (id),
    consent_type         text        NOT NULL CHECK (consent_type IN ('DEVICE_MONITORING','MICROPHONE','CLOUD_SPEECH',
                                                                      'CAMERA_PRESENCE','CAMERA_READING','MEDIA_RETENTION')),
    consent_text_version text        NOT NULL,
    granted_at           timestamptz NOT NULL,
    revoked_at           timestamptz
);
CREATE UNIQUE INDEX consent_active_uq ON profile.consent (student_id, consent_type) WHERE revoked_at IS NULL;

CREATE TABLE profile.onboarding_run (
    id                     uuid PRIMARY KEY,
    household_id           uuid        NOT NULL REFERENCES iam.household (id),
    status                 text        NOT NULL CHECK (status IN ('IN_PROGRESS','COMPLETED','DISCARDED')),
    steps                  jsonb       NOT NULL DEFAULT '{}',  -- drafts; CREDENTIALS holds a password hash only (D-75)
    student_id             uuid REFERENCES profile.student (id),
    started_by_parent_id   uuid        NOT NULL REFERENCES iam.parent (id),
    completed_by_parent_id uuid REFERENCES iam.parent (id),
    started_at             timestamptz NOT NULL,
    completed_at           timestamptz,
    discarded_at           timestamptz,
    created_at             timestamptz NOT NULL DEFAULT now(),
    updated_at             timestamptz NOT NULL DEFAULT now(),
    version                int         NOT NULL DEFAULT 0,
    CHECK (status <> 'COMPLETED' OR student_id IS NOT NULL)
);
CREATE UNIQUE INDEX onboarding_run_in_progress_uq ON profile.onboarding_run (household_id) WHERE status = 'IN_PROGRESS';
