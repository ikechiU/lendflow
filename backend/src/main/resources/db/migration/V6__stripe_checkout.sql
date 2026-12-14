-- Card payments on Stripe Checkout.

-- One row per Checkout Session a borrower opens. The payment itself lands in repayments (source
-- STRIPE, keyed on the PaymentIntent id) once Stripe's webhook confirms it.
CREATE TABLE checkout_sessions (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stripe_session_id  VARCHAR(100)   NOT NULL,
    url                VARCHAR(1000)  NOT NULL,
    loan_id            BIGINT         NOT NULL REFERENCES loans (id) ON DELETE CASCADE,
    installment_id     BIGINT         NOT NULL REFERENCES installments (id) ON DELETE CASCADE,
    borrower_id        BIGINT         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    attempt            INTEGER        NOT NULL,
    amount             NUMERIC(19, 2) NOT NULL,
    status             VARCHAR(10)    NOT NULL DEFAULT 'OPEN',
    repayment_id       BIGINT         REFERENCES repayments (id) ON DELETE SET NULL,
    problem            VARCHAR(500),
    expires_at         TIMESTAMPTZ    NOT NULL,
    created_at         TIMESTAMPTZ    NOT NULL,
    updated_at         TIMESTAMPTZ    NOT NULL,
    CONSTRAINT checkout_sessions_stripe_key UNIQUE (stripe_session_id),
    CONSTRAINT checkout_sessions_attempt_key UNIQUE (installment_id, attempt),
    CONSTRAINT checkout_sessions_amount_check CHECK (amount > 0),
    -- REVIEW: Stripe took the money but it could not be applied (loan already paid off, or more than
    -- was owed by then). Kept for a person to refund.
    CONSTRAINT checkout_sessions_status_check CHECK (status IN ('OPEN', 'PAID', 'FAILED', 'EXPIRED', 'REVIEW'))
);

CREATE INDEX checkout_sessions_loan_idx ON checkout_sessions (loan_id, created_at DESC);

-- Every webhook event processed, by Stripe's event id. Stripe delivers at least once; an id already
-- here is acknowledged and skipped.
CREATE TABLE stripe_events (
    id           VARCHAR(100) PRIMARY KEY,
    type         VARCHAR(100) NOT NULL,
    received_at  TIMESTAMPTZ  NOT NULL
);
