-- An approved application becomes DISBURSED once its loan is created.
ALTER TABLE loan_applications DROP CONSTRAINT loan_applications_status_check;
ALTER TABLE loan_applications ADD CONSTRAINT loan_applications_status_check CHECK (status IN
    ('DRAFT', 'SUBMITTED', 'PENDING_SECOND_APPROVAL', 'APPROVED', 'DECLINED', 'WITHDRAWN', 'DISBURSED'));

-- A disbursed loan. Its terms are copied from the application's snapshot, and its schedule is fixed
-- at disbursement. Overdue is not a status: it is days past due above 0 on an ACTIVE loan.
CREATE TABLE loans (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_id     BIGINT         NOT NULL REFERENCES loan_applications (id) ON DELETE CASCADE,
    borrower_id        BIGINT         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    product_id         BIGINT         NOT NULL REFERENCES loan_products (id),
    status             VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    currency           VARCHAR(3)     NOT NULL DEFAULT 'USD',
    principal          NUMERIC(19, 2) NOT NULL,
    annual_rate        NUMERIC(9, 6)  NOT NULL,
    interest_method    VARCHAR(20)    NOT NULL,
    frequency          VARCHAR(10)    NOT NULL,
    term_count         INTEGER        NOT NULL,
    fee                NUMERIC(19, 2) NOT NULL,
    net_disbursed      NUMERIC(19, 2) NOT NULL,
    total_interest     NUMERIC(19, 2) NOT NULL,
    installment_amount NUMERIC(19, 2) NOT NULL,
    apr                NUMERIC(9, 6)  NOT NULL,
    disbursed_on       DATE           NOT NULL,
    maturity_date      DATE           NOT NULL,
    closed_on          DATE,
    disbursed_by       BIGINT         REFERENCES users (id) ON DELETE SET NULL,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version            BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT loans_application_key UNIQUE (application_id),
    CONSTRAINT loans_status_check CHECK (status IN ('ACTIVE', 'CLOSED', 'WRITTEN_OFF')),
    CONSTRAINT loans_amounts_check CHECK (principal > 0 AND fee >= 0 AND net_disbursed = principal - fee
        AND total_interest >= 0 AND installment_amount > 0 AND term_count >= 1 AND annual_rate >= 0),
    CONSTRAINT loans_closed_check CHECK ((status = 'ACTIVE') = (closed_on IS NULL))
);

CREATE INDEX loans_borrower_idx ON loans (borrower_id);
CREATE INDEX loans_status_idx ON loans (status, disbursed_on DESC);

-- One row per scheduled payment. *_due is what the schedule (and later the late fee) asks for;
-- *_paid is what repayments have covered so far.
CREATE TABLE installments (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_id        BIGINT         NOT NULL REFERENCES loans (id) ON DELETE CASCADE,
    number         INTEGER        NOT NULL,
    due_date       DATE           NOT NULL,
    principal_due  NUMERIC(19, 2) NOT NULL,
    interest_due   NUMERIC(19, 2) NOT NULL,
    penalty_due    NUMERIC(19, 2) NOT NULL DEFAULT 0,
    principal_paid NUMERIC(19, 2) NOT NULL DEFAULT 0,
    interest_paid  NUMERIC(19, 2) NOT NULL DEFAULT 0,
    penalty_paid   NUMERIC(19, 2) NOT NULL DEFAULT 0,
    status         VARCHAR(10)    NOT NULL DEFAULT 'DUE',
    penalty_applied_at TIMESTAMPTZ,
    paid_on        DATE,
    CONSTRAINT installments_number_key UNIQUE (loan_id, number),
    CONSTRAINT installments_status_check CHECK (status IN ('DUE', 'OVERDUE', 'PAID')),
    CONSTRAINT installments_amounts_check CHECK (principal_due >= 0 AND interest_due >= 0 AND penalty_due >= 0
        AND principal_paid BETWEEN 0 AND principal_due
        AND interest_paid BETWEEN 0 AND interest_due
        AND penalty_paid BETWEEN 0 AND penalty_due),
    CONSTRAINT installments_paid_check CHECK ((status = 'PAID') = (paid_on IS NOT NULL))
);

-- The daily job scans only unpaid installments by due date.
CREATE INDEX installments_unpaid_due_idx ON installments (due_date) WHERE status IN ('DUE', 'OVERDUE');

CREATE TABLE repayments (
    id                       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_id                  BIGINT         NOT NULL REFERENCES loans (id) ON DELETE CASCADE,
    amount                   NUMERIC(19, 2) NOT NULL,
    received_on              DATE           NOT NULL,
    source                   VARCHAR(10)    NOT NULL,
    stripe_payment_intent_id VARCHAR(100),
    note                     VARCHAR(500),
    recorded_by              BIGINT         REFERENCES users (id) ON DELETE SET NULL,
    created_at               TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT repayments_amount_check CHECK (amount > 0),
    CONSTRAINT repayments_source_check CHECK (source IN ('MANUAL', 'STRIPE')),
    CONSTRAINT repayments_stripe_key UNIQUE (stripe_payment_intent_id)
);

CREATE INDEX repayments_loan_idx ON repayments (loan_id, received_on);

-- How each repayment was split across installments: penalty, then interest, then principal.
CREATE TABLE repayment_allocations (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    repayment_id   BIGINT         NOT NULL REFERENCES repayments (id) ON DELETE CASCADE,
    installment_id BIGINT         NOT NULL REFERENCES installments (id) ON DELETE CASCADE,
    penalty        NUMERIC(19, 2) NOT NULL,
    interest       NUMERIC(19, 2) NOT NULL,
    principal      NUMERIC(19, 2) NOT NULL,
    CONSTRAINT repayment_allocations_key UNIQUE (repayment_id, installment_id),
    CONSTRAINT repayment_allocations_amounts_check CHECK (penalty >= 0 AND interest >= 0 AND principal >= 0
        AND penalty + interest + principal > 0)
);

CREATE INDEX repayment_allocations_installment_idx ON repayment_allocations (installment_id);

-- Generic Idempotency-Key support: a retried request with the same key and body gets the original
-- result instead of acting twice; the same key with a different body is rejected.
CREATE TABLE idempotency_keys (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    idempotency_key VARCHAR(100) NOT NULL,
    user_id         BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    request_hash    VARCHAR(64)  NOT NULL,
    response_status INTEGER      NOT NULL,
    resource_id     BIGINT       NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT idempotency_keys_key UNIQUE (user_id, idempotency_key)
);
