-- The in-app Outbox: every notification a user gets, whether or not it is also emailed.
-- One reminder of each kind per installment, however often the reminder job runs.
CREATE TABLE notifications (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    loan_id        BIGINT       REFERENCES loans (id) ON DELETE CASCADE,
    installment_id BIGINT       REFERENCES installments (id) ON DELETE CASCADE,
    kind           VARCHAR(30)  NOT NULL,
    title          VARCHAR(200) NOT NULL,
    body           TEXT         NOT NULL,
    business_date  DATE         NOT NULL,
    read_at        TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT notifications_kind_check CHECK (kind IN ('PAYMENT_DUE_SOON', 'PAYMENT_DUE_TODAY')),
    CONSTRAINT notifications_once_key UNIQUE (installment_id, kind)
);

CREATE INDEX notifications_user_idx ON notifications (user_id, id DESC);

-- Addresses that receive a user's reminders by email: a registered account's own address, or a demo
-- visitor's address following a shared demo account. Nothing but the confirmation email is sent to
-- an address until its owner clicks the link in it. The demo reset deletes them all.
CREATE TABLE email_recipients (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id              BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    email                VARCHAR(254) NOT NULL,
    kind                 VARCHAR(10)  NOT NULL,
    confirm_token_hash   VARCHAR(64),
    confirm_expires_at   TIMESTAMPTZ,
    confirmation_sent_at TIMESTAMPTZ,
    confirmed_at         TIMESTAMPTZ,
    unsubscribe_token    VARCHAR(64)  NOT NULL,
    unsubscribed_at      TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT email_recipients_kind_check CHECK (kind IN ('ACCOUNT', 'VISITOR')),
    CONSTRAINT email_recipients_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT email_recipients_user_email_key UNIQUE (user_id, email),
    CONSTRAINT email_recipients_unsubscribe_key UNIQUE (unsubscribe_token)
);

CREATE UNIQUE INDEX email_recipients_confirm_token_idx ON email_recipients (confirm_token_hash)
    WHERE confirm_token_hash IS NOT NULL;

-- Every email the app means to send. The dispatcher sends PENDING ones and records the outcome;
-- SKIPPED means the app chose not to send (mail not configured, or the address is not allowed).
CREATE TABLE emails (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient_id    BIGINT       NOT NULL REFERENCES email_recipients (id) ON DELETE CASCADE,
    notification_id BIGINT       REFERENCES notifications (id) ON DELETE CASCADE,
    kind            VARCHAR(10)  NOT NULL,
    to_address      VARCHAR(254) NOT NULL,
    subject         VARCHAR(200) NOT NULL,
    body            TEXT         NOT NULL,
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    attempts        INTEGER      NOT NULL DEFAULT 0,
    last_error      VARCHAR(500),
    sent_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT emails_kind_check CHECK (kind IN ('CONFIRM', 'REMINDER')),
    CONSTRAINT emails_status_check CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT emails_once_key UNIQUE (notification_id, recipient_id)
);

CREATE INDEX emails_pending_idx ON emails (id) WHERE status = 'PENDING';
