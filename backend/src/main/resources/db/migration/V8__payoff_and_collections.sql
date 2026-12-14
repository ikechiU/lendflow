-- Early payoff: interest forgiven when a loan is settled before the end of its schedule. The schedule
-- itself (interest_due) never changes; what is still owed is due - paid - waived.
ALTER TABLE installments ADD COLUMN interest_waived NUMERIC(19, 2) NOT NULL DEFAULT 0;
ALTER TABLE installments DROP CONSTRAINT installments_amounts_check;
ALTER TABLE installments ADD CONSTRAINT installments_amounts_check CHECK (principal_due >= 0 AND interest_due >= 0
    AND penalty_due >= 0
    AND principal_paid BETWEEN 0 AND principal_due
    AND interest_paid >= 0 AND interest_waived >= 0 AND interest_paid + interest_waived <= interest_due
    AND penalty_paid BETWEEN 0 AND penalty_due);

-- A card payment is either the next installment or the whole loan.
ALTER TABLE checkout_sessions ADD COLUMN purpose VARCHAR(12) NOT NULL DEFAULT 'INSTALLMENT';
ALTER TABLE checkout_sessions ADD CONSTRAINT checkout_sessions_purpose_check
    CHECK (purpose IN ('INSTALLMENT', 'PAYOFF'));

-- Collections: each contact with a late borrower, and any promise to pay.
CREATE TABLE collection_notes (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_id         BIGINT         NOT NULL REFERENCES loans (id) ON DELETE CASCADE,
    author_id       BIGINT         REFERENCES users (id) ON DELETE SET NULL,
    outcome         VARCHAR(20)    NOT NULL,
    promised_amount NUMERIC(19, 2),
    promised_date   DATE,
    note            VARCHAR(500),
    -- The business date of the contact, so the time machine ages promises like everything else.
    contacted_on    DATE           NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL,
    CONSTRAINT collection_notes_outcome_check
        CHECK (outcome IN ('NO_ANSWER', 'LEFT_MESSAGE', 'SPOKE', 'PROMISE_TO_PAY', 'DISPUTE')),
    CONSTRAINT collection_notes_promise_check CHECK (
        (outcome = 'PROMISE_TO_PAY') = (promised_amount IS NOT NULL AND promised_date IS NOT NULL)),
    CONSTRAINT collection_notes_promised_amount_check CHECK (promised_amount IS NULL OR promised_amount > 0)
);

CREATE INDEX collection_notes_loan_idx ON collection_notes (loan_id, id DESC);
