-- Signing in without a passkey: login name + password + a code from an authenticator app (TOTP). Only for people
-- who chose it (e.g. a Linux computer without a passkey store), so in its own table, one row per person.
CREATE TABLE password_login (
    user_id        UUID          PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    -- what the person types, stored in lower case (unique without regard to case)
    login_name     VARCHAR(50)   NOT NULL UNIQUE,
    -- PBKDF2, with algorithm, rounds and salt in the text (PasswordHashing)
    password_hash  VARCHAR(200)  NOT NULL,
    -- the shared secret of the authenticator app (Base32)
    totp_secret    VARCHAR(64)   NOT NULL,
    -- the last time step a code was accepted for: every code counts only once
    last_totp_step BIGINT        NOT NULL DEFAULT 0,
    date_created   TIMESTAMPTZ   NOT NULL
);

-- One-time recovery codes for a lost phone (instead of the app code); only the SHA-256 hash, deleted when used
CREATE TABLE recovery_code (
    code_hash  VARCHAR(64)  PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES app_user(id) ON DELETE CASCADE
);

CREATE INDEX ix_recovery_code_user ON recovery_code (user_id);
