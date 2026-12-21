-- Login protection (ARCH-05 §5.1): failures, lockout that doubles, TOTP replay guard.
ALTER TABLE iam.user_account
    ADD COLUMN failed_login_count int    NOT NULL DEFAULT 0,
    ADD COLUMN lockout_level      int    NOT NULL DEFAULT 0,
    ADD COLUMN locked_until       timestamptz,
    ADD COLUMN totp_last_step     bigint;

-- Parents log in with their e-mail address, kept lower-case in username.
CREATE UNIQUE INDEX user_account_username_lower_ux ON iam.user_account (lower(username));

-- Server-side sessions (Spring Session JDBC, standard PostgreSQL layout).
CREATE TABLE iam.spring_session (
    primary_id            char(36)     NOT NULL,
    session_id            char(36)     NOT NULL,
    creation_time         bigint       NOT NULL,
    last_access_time      bigint       NOT NULL,
    max_inactive_interval int          NOT NULL,
    expiry_time           bigint       NOT NULL,
    principal_name        varchar(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);
CREATE UNIQUE INDEX spring_session_ix1 ON iam.spring_session (session_id);
CREATE INDEX spring_session_ix2 ON iam.spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON iam.spring_session (principal_name);

CREATE TABLE iam.spring_session_attributes (
    session_primary_id char(36)     NOT NULL,
    attribute_name     varchar(200) NOT NULL,
    attribute_bytes    bytea        NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES iam.spring_session (primary_id) ON DELETE CASCADE
);
