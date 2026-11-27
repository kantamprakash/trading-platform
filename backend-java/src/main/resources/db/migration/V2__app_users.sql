-- Dashboard login: password (bcrypt) + TOTP authenticator code.
CREATE TABLE app_users (
    id                    BIGSERIAL PRIMARY KEY,
    username              VARCHAR(64)  NOT NULL UNIQUE,
    password_hash         VARCHAR(100) NOT NULL,
    totp_secret_encrypted TEXT,                 -- null until the authenticator is enrolled
    totp_last_step        BIGINT,               -- last accepted 30s step, blocks code reuse
    failed_attempts       INTEGER      NOT NULL DEFAULT 0,
    locked_until          TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_login_at         TIMESTAMPTZ
);
