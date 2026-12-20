-- Platform kernel tables (ARCH-02 §4). Platform is upstream of every module, so it holds household_id
-- without foreign keys to iam (E2, D-79).

CREATE TABLE platform.media_asset (
    id               uuid PRIMARY KEY,
    household_id     uuid        NOT NULL,
    kind             text        NOT NULL CHECK (kind IN ('PDF','PAGE_IMAGE','AUDIO_READING','AUDIO_ANSWER','PHOTO_WORK','REPORT','ILLUSTRATION')),
    bucket           text        NOT NULL,
    object_key       text        NOT NULL,
    content_type     text        NOT NULL,
    size_bytes       bigint      NOT NULL CHECK (size_bytes >= 0),
    sha256           char(64)    NOT NULL,
    retention_class  text        NOT NULL CHECK (retention_class IN ('PERMANENT','RAW_MEDIA_30D')),
    delete_after     timestamptz,
    deleted_at       timestamptz,
    created_by_actor jsonb       NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (bucket, object_key),
    CHECK (retention_class <> 'RAW_MEDIA_30D' OR delete_after IS NOT NULL)
);
CREATE INDEX media_asset_purge_idx ON platform.media_asset (delete_after) WHERE deleted_at IS NULL;
CREATE INDEX media_asset_sha_idx ON platform.media_asset (household_id, sha256);

CREATE TABLE platform.audit_log (
    id             uuid PRIMARY KEY,
    seq            bigint GENERATED ALWAYS AS IDENTITY UNIQUE,  -- chain order
    household_id   uuid        NOT NULL,
    occurred_at    timestamptz NOT NULL,
    actor_type     text        NOT NULL CHECK (actor_type IN ('STUDENT','PARENT','SYSTEM','AI_AGENT','DEVICE','ADMIN')),
    actor_id       text,
    action         text        NOT NULL,
    entity_type    text        NOT NULL,
    entity_id      uuid,
    details        jsonb       NOT NULL DEFAULT '{}',
    reason         text,
    correlation_id uuid,
    prev_hash      char(64),
    hash           char(64)    NOT NULL
);
CREATE INDEX audit_log_household_idx ON platform.audit_log (household_id, occurred_at DESC);
CREATE INDEX audit_log_entity_idx ON platform.audit_log (entity_type, entity_id);

-- Append-only guard (E7)
CREATE FUNCTION platform.reject_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'table %.% is append-only', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'P0001';
END $$;
CREATE TRIGGER audit_log_append_only BEFORE UPDATE OR DELETE ON platform.audit_log
    FOR EACH ROW EXECUTE FUNCTION platform.reject_change();
CREATE TRIGGER audit_log_no_truncate BEFORE TRUNCATE ON platform.audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION platform.reject_change();

CREATE TABLE platform.inbox_message (
    consumer     text        NOT NULL,
    message_id   uuid        NOT NULL,
    processed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, message_id)
);

-- Document registry (OQ-6, E2*): written by content, referenced by curriculum and content.
CREATE TABLE platform.document (
    id                   uuid PRIMARY KEY,
    household_id         uuid        NOT NULL,
    doc_type             text        NOT NULL CHECK (doc_type IN ('PROGRAM','TEXTBOOK','WORKBOOK','READER','OTHER')),
    title                text        NOT NULL,
    authors              text,
    publisher            text,
    publication_year     smallint,
    isbn                 text,
    subject_id           uuid,      -- curriculum.subject (no FK: platform is upstream, D-79)
    grade_from           smallint CHECK (grade_from BETWEEN 1 AND 12),
    grade_to             smallint CHECK (grade_to BETWEEN 1 AND 12),
    student_visible      boolean     NOT NULL DEFAULT true,
    created_by_parent_id uuid        NOT NULL,
    created_at           timestamptz NOT NULL DEFAULT now(),
    CHECK (grade_from IS NULL OR grade_to IS NULL OR grade_from <= grade_to)
);
CREATE INDEX document_household_idx ON platform.document (household_id, created_at DESC);

CREATE TABLE platform.document_version (
    id                    uuid PRIMARY KEY,
    document_id           uuid        NOT NULL REFERENCES platform.document (id),
    version_no            int         NOT NULL,
    media_asset_id        uuid        NOT NULL REFERENCES platform.media_asset (id),
    sha256                char(64)    NOT NULL,
    page_count            int,
    status                text        NOT NULL CHECK (status IN ('UPLOADED','PROCESSING','EXTRACTED','IN_REVIEW','ACTIVE','SUPERSEDED','FAILED')),
    status_reason         text,
    has_text_layer        boolean,
    ocr_required          boolean,
    parsed_ref            text,
    uploaded_by_parent_id uuid        NOT NULL,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    version               int         NOT NULL DEFAULT 0,
    UNIQUE (document_id, version_no)
);
CREATE UNIQUE INDEX document_version_one_active ON platform.document_version (document_id) WHERE status = 'ACTIVE';
CREATE INDEX document_version_sha_idx ON platform.document_version (sha256);
