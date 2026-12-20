-- Identity minimum for the content slice (ARCH-02 §5). Full accounts, sessions and TOTP come with E-02.
CREATE TABLE iam.household (
    id         uuid PRIMARY KEY,
    name       text        NOT NULL,
    timezone   text        NOT NULL DEFAULT 'Europe/Kyiv',
    locale     text        NOT NULL DEFAULT 'uk',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    version    int         NOT NULL DEFAULT 0
);

CREATE TABLE iam.user_account (
    id              uuid PRIMARY KEY,
    household_id    uuid        NOT NULL REFERENCES iam.household (id),
    username        text        NOT NULL UNIQUE,
    password_hash   text        NOT NULL,
    role            text        NOT NULL CHECK (role IN ('PARENT','STUDENT','ADMIN')),
    totp_secret_enc bytea,
    status          text        NOT NULL CHECK (status IN ('ACTIVE','DISABLED')),
    last_login_at   timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         int         NOT NULL DEFAULT 0
);

CREATE TABLE iam.parent (
    id                 uuid PRIMARY KEY,
    household_id       uuid  NOT NULL REFERENCES iam.household (id),
    user_account_id    uuid  NOT NULL UNIQUE REFERENCES iam.user_account (id),
    display_name       text  NOT NULL,
    email              text,
    notification_prefs jsonb NOT NULL DEFAULT '{}'
);
