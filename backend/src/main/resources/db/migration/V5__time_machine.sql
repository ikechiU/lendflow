-- The demo's time machine: how many days the business date runs ahead of the real date.
-- One row only. Outside the demo profile nothing changes it, so it stays 0.
CREATE TABLE time_machine (
    id           SMALLINT    PRIMARY KEY DEFAULT 1,
    offset_days  INTEGER     NOT NULL DEFAULT 0,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT time_machine_single_row CHECK (id = 1)
);

INSERT INTO time_machine (id) VALUES (1);
