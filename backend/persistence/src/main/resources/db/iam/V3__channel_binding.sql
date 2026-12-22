-- Parent channel bindings (ARCH-02 iam.channel_binding, S-18.1, D-110). A parent asks the console for a one-time
-- pairing code (a PENDING row holding only its SHA-256) and sends it to the bot; the bot's long polling verifies it and
-- stores the Telegram user and chat. Only VERIFIED private chats are ever served (ARCH-05 TP1).
CREATE TABLE iam.channel_binding (
    id                 uuid PRIMARY KEY,
    household_id       uuid        NOT NULL REFERENCES iam.household (id),
    parent_id          uuid        NOT NULL REFERENCES iam.parent (id),
    channel            text        NOT NULL CHECK (channel IN ('TELEGRAM')),
    external_user_id   text,
    chat_id            text,
    status             text        NOT NULL CHECK (status IN ('PENDING', 'VERIFIED', 'REVOKED')),
    pairing_code_hash  char(64),
    pairing_expires_at timestamptz,
    created_at         timestamptz NOT NULL,
    verified_at        timestamptz,
    revoked_at         timestamptz,
    version            int         NOT NULL DEFAULT 0,
    CONSTRAINT channel_binding_verified_check
        CHECK (status <> 'VERIFIED' OR (external_user_id IS NOT NULL AND chat_id IS NOT NULL AND verified_at IS NOT NULL)),
    CONSTRAINT channel_binding_pending_check
        CHECK (status <> 'PENDING' OR (pairing_code_hash IS NOT NULL AND pairing_expires_at IS NOT NULL))
);

CREATE UNIQUE INDEX channel_binding_verified_uq ON iam.channel_binding (channel, external_user_id) WHERE status = 'VERIFIED';
CREATE UNIQUE INDEX channel_binding_code_uq ON iam.channel_binding (pairing_code_hash) WHERE status = 'PENDING';
CREATE INDEX channel_binding_parent_idx ON iam.channel_binding (parent_id);
