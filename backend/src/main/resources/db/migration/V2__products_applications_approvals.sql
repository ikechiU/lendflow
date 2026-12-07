-- Loan products. Rates are fractions (0.1299 = 12.99%). A PERCENT fee is a fraction of the
-- principal; a FLAT fee is dollars. Admins edit products; applications snapshot the terms they
-- were priced with, so a later product change never reprices a submitted application.
CREATE TABLE loan_products (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code            VARCHAR(40)    NOT NULL,
    name            VARCHAR(80)    NOT NULL,
    description     VARCHAR(300)   NOT NULL DEFAULT '',
    min_amount      NUMERIC(19, 2) NOT NULL,
    max_amount      NUMERIC(19, 2) NOT NULL,
    min_term        INTEGER        NOT NULL,
    max_term        INTEGER        NOT NULL,
    frequency       VARCHAR(10)    NOT NULL,
    interest_method VARCHAR(20)    NOT NULL,
    annual_rate     NUMERIC(9, 6)  NOT NULL,
    fee_type        VARCHAR(10)    NOT NULL DEFAULT 'FLAT',
    fee_value       NUMERIC(19, 6) NOT NULL DEFAULT 0,
    grace_days      INTEGER        NOT NULL DEFAULT 3,
    late_fee_rate   NUMERIC(9, 6)  NOT NULL DEFAULT 0.05,
    active          BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version         BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT loan_products_code_key UNIQUE (code),
    CONSTRAINT loan_products_amounts_check CHECK (min_amount >= 100 AND max_amount >= min_amount AND max_amount <= 1000000),
    CONSTRAINT loan_products_terms_check CHECK (min_term >= 1 AND max_term >= min_term
        AND max_term <= CASE frequency WHEN 'WEEKLY' THEN 520 ELSE 360 END),
    CONSTRAINT loan_products_frequency_check CHECK (frequency IN ('MONTHLY', 'WEEKLY')),
    CONSTRAINT loan_products_method_check CHECK (interest_method IN ('FLAT', 'REDUCING_BALANCE')),
    CONSTRAINT loan_products_rate_check CHECK (annual_rate >= 0 AND annual_rate <= 1),
    CONSTRAINT loan_products_fee_check CHECK (fee_type IN ('PERCENT', 'FLAT') AND fee_value >= 0
        AND (fee_type = 'FLAT' OR fee_value < 1)),
    CONSTRAINT loan_products_grace_check CHECK (grace_days BETWEEN 0 AND 30),
    CONSTRAINT loan_products_late_fee_check CHECK (late_fee_rate >= 0 AND late_fee_rate <= 0.5)
);

-- Loan applications. DRAFT rows hold whatever the borrower has typed so far (autosave), so the
-- loan fields are nullable until submission; the CHECK below requires them from SUBMITTED on.
CREATE TABLE loan_applications (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    borrower_id           BIGINT         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    product_id            BIGINT         NOT NULL REFERENCES loan_products (id),
    status                VARCHAR(30)    NOT NULL DEFAULT 'DRAFT',
    amount                NUMERIC(19, 2),
    term_count            INTEGER,
    purpose               VARCHAR(200),
    employment_status     VARCHAR(20),
    monthly_income        NUMERIC(19, 2),
    monthly_debt_payments NUMERIC(19, 2),
    housing_payment       NUMERIC(19, 2),
    -- Terms snapshot, taken at submission.
    annual_rate           NUMERIC(9, 6),
    interest_method       VARCHAR(20),
    frequency             VARCHAR(10),
    fee_type              VARCHAR(10),
    fee_value             NUMERIC(19, 6),
    installment_amount    NUMERIC(19, 2),
    apr                   NUMERIC(9, 6),
    dti_ratio             NUMERIC(9, 4),
    submitted_at          TIMESTAMPTZ,
    decided_at            TIMESTAMPTZ,
    created_at            TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version               BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT loan_applications_status_check CHECK (status IN
        ('DRAFT', 'SUBMITTED', 'PENDING_SECOND_APPROVAL', 'APPROVED', 'DECLINED', 'WITHDRAWN')),
    CONSTRAINT loan_applications_employment_check CHECK (employment_status IS NULL OR employment_status IN
        ('EMPLOYED', 'SELF_EMPLOYED', 'RETIRED', 'STUDENT', 'UNEMPLOYED')),
    CONSTRAINT loan_applications_amounts_check CHECK ((amount IS NULL OR amount > 0)
        AND (term_count IS NULL OR term_count >= 1)
        AND (monthly_income IS NULL OR monthly_income >= 0)
        AND (monthly_debt_payments IS NULL OR monthly_debt_payments >= 0)
        AND (housing_payment IS NULL OR housing_payment >= 0)),
    CONSTRAINT loan_applications_submitted_complete CHECK (status IN ('DRAFT', 'WITHDRAWN') OR (
        amount IS NOT NULL AND term_count IS NOT NULL AND monthly_income > 0
        AND monthly_debt_payments IS NOT NULL AND housing_payment IS NOT NULL
        AND annual_rate IS NOT NULL AND installment_amount IS NOT NULL AND apr IS NOT NULL
        AND dti_ratio IS NOT NULL AND submitted_at IS NOT NULL))
);

CREATE INDEX loan_applications_borrower_idx ON loan_applications (borrower_id, created_at DESC);
CREATE INDEX loan_applications_status_idx ON loan_applications (status, submitted_at);

-- Maker-checker decisions. Level 1 is the first decision on a submitted application; level 2 is the
-- second approval of an amount above the first approver's limit. The service layer enforces the
-- rules; these constraints are the backstop: one decision per approver, one per level.
CREATE TABLE application_approvals (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_id BIGINT       NOT NULL REFERENCES loan_applications (id) ON DELETE CASCADE,
    approver_id    BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    approver_level SMALLINT     NOT NULL,
    decision       VARCHAR(10)  NOT NULL,
    note           VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT application_approvals_approver_key UNIQUE (application_id, approver_id),
    CONSTRAINT application_approvals_level_key UNIQUE (application_id, approver_level),
    CONSTRAINT application_approvals_level_check CHECK (approver_level IN (1, 2)),
    CONSTRAINT application_approvals_decision_check CHECK (decision IN ('APPROVED', 'DECLINED'))
);

-- Append-only audit trail. Every status transition writes one row; the application timeline is
-- read from here.
CREATE TABLE audit_events (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id    BIGINT REFERENCES users (id) ON DELETE SET NULL,
    entity_type VARCHAR(30)  NOT NULL,
    entity_id   BIGINT       NOT NULL,
    action      VARCHAR(40)  NOT NULL,
    from_status VARCHAR(30),
    to_status   VARCHAR(30),
    note        VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX audit_events_entity_idx ON audit_events (entity_type, entity_id, created_at);
