-- Users of every role. Demo users have no password: they sign in through demo-login only.
CREATE TABLE users (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email          VARCHAR(254)  NOT NULL,
    password_hash  VARCHAR(100),
    full_name      VARCHAR(120)  NOT NULL,
    role           VARCHAR(20)   NOT NULL,
    approval_limit NUMERIC(19, 2) NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT users_email_key UNIQUE (email),
    CONSTRAINT users_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT users_role_check CHECK (role IN ('BORROWER', 'LOAN_OFFICER', 'ADMIN')),
    CONSTRAINT users_approval_limit_check CHECK (approval_limit >= 0)
);

-- Refresh tokens are stored only as SHA-256 hashes. Each login starts a family; every refresh
-- revokes the presented token and issues the next one in the same family. Presenting a revoked
-- token again means it was stolen or replayed, so the whole family is revoked.
CREATE TABLE refresh_tokens (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    token_hash  VARCHAR(64) NOT NULL,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    family_id   UUID        NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT refresh_tokens_token_hash_key UNIQUE (token_hash)
);

CREATE INDEX refresh_tokens_family_idx ON refresh_tokens (family_id);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);
