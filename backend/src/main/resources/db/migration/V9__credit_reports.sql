-- Credit reports: what the bureau returned for an application, kept as received. Rows are never
-- updated; a later check adds another report.
CREATE TABLE credit_reports (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_id BIGINT       NOT NULL REFERENCES loan_applications (id) ON DELETE CASCADE,
    requested_by   BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    provider       VARCHAR(60)  NOT NULL,
    reference      VARCHAR(60)  NOT NULL,
    -- Null when the bureau has no file, or too little history to score.
    score          INTEGER,
    inquiries      INTEGER      NOT NULL,
    -- The business date of the check, so the time machine ages reports like everything else.
    pulled_on      DATE         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT credit_reports_score_check CHECK (score IS NULL OR score BETWEEN 300 AND 850),
    CONSTRAINT credit_reports_inquiries_check CHECK (inquiries >= 0)
);

CREATE INDEX credit_reports_application_idx ON credit_reports (application_id, id DESC);

CREATE TABLE credit_tradelines (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_id       BIGINT         NOT NULL REFERENCES credit_reports (id) ON DELETE CASCADE,
    kind            VARCHAR(20)    NOT NULL,
    status          VARCHAR(20)    NOT NULL,
    lender          VARCHAR(80)    NOT NULL,
    opened_on       DATE           NOT NULL,
    credit_limit    NUMERIC(19, 2) NOT NULL,
    balance         NUMERIC(19, 2) NOT NULL,
    monthly_payment NUMERIC(19, 2) NOT NULL,
    late_payments   INTEGER        NOT NULL,
    CONSTRAINT credit_tradelines_kind_check
        CHECK (kind IN ('CREDIT_CARD', 'AUTO', 'STUDENT', 'PERSONAL', 'MORTGAGE')),
    CONSTRAINT credit_tradelines_status_check CHECK (status IN ('OPEN', 'CLOSED', 'IN_COLLECTION')),
    CONSTRAINT credit_tradelines_amounts_check CHECK (credit_limit >= 0 AND balance >= 0 AND monthly_payment >= 0
        AND late_payments >= 0)
);

CREATE INDEX credit_tradelines_report_idx ON credit_tradelines (report_id);
