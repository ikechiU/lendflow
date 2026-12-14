-- Late-fee terms are copied onto each loan at disbursement, so later product edits never change
-- the terms of a loan already paid out. Existing loans take their product's current terms.
ALTER TABLE loans ADD COLUMN grace_days INTEGER, ADD COLUMN late_fee_rate NUMERIC(9, 6);
UPDATE loans l SET grace_days = p.grace_days, late_fee_rate = p.late_fee_rate FROM loan_products p WHERE p.id = l.product_id;
ALTER TABLE loans ALTER COLUMN grace_days SET NOT NULL, ALTER COLUMN late_fee_rate SET NOT NULL,
    ADD CONSTRAINT loans_late_fee_check CHECK (grace_days >= 0 AND late_fee_rate >= 0);

-- One row per run of the daily servicing job (scheduled or started by an admin). At most one run
-- is RUNNING at a time: a second start fails on the partial unique index instead of overlapping.
CREATE TABLE servicing_runs (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    business_date        DATE           NOT NULL,
    kind                 VARCHAR(10)    NOT NULL,
    started_by           BIGINT         REFERENCES users (id) ON DELETE SET NULL,
    status               VARCHAR(10)    NOT NULL DEFAULT 'RUNNING',
    started_at           TIMESTAMPTZ    NOT NULL,
    finished_at          TIMESTAMPTZ,
    loans_checked        INTEGER        NOT NULL DEFAULT 0,
    installments_overdue INTEGER        NOT NULL DEFAULT 0,
    late_fees            INTEGER        NOT NULL DEFAULT 0,
    late_fee_total       NUMERIC(19, 2) NOT NULL DEFAULT 0,
    loans_failed         INTEGER        NOT NULL DEFAULT 0,
    CONSTRAINT servicing_runs_kind_check CHECK (kind IN ('SCHEDULED', 'MANUAL')),
    CONSTRAINT servicing_runs_status_check CHECK (status IN ('RUNNING', 'DONE', 'FAILED')),
    CONSTRAINT servicing_runs_finished_check CHECK ((status = 'RUNNING') = (finished_at IS NULL))
);

CREATE UNIQUE INDEX servicing_runs_one_running ON servicing_runs ((true)) WHERE status = 'RUNNING';
CREATE INDEX servicing_runs_recent_idx ON servicing_runs (business_date DESC, id DESC);
