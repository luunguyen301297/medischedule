-- Patient AI context consent, automatic follow-up dedupe and per-medication reminders.
-- No existing rows are backfilled; dedupe_key remains NULL for existing/manual notifications.

ALTER TABLE notification
    ADD COLUMN dedupe_key VARCHAR(180);

ALTER TABLE notification DROP CONSTRAINT IF EXISTS ck_notification_type;
ALTER TABLE notification ADD CONSTRAINT ck_notification_type
    CHECK (type IS NULL OR type IN (
        'FOLLOW_UP',
        'APPOINTMENT_RESCHEDULED',
        'APPOINTMENT_REASSIGNED',
        'APPOINTMENT_CANCELLED',
        'DOCTOR_REQUEST_SCHEDULED',
        'DOCTOR_REQUEST_REJECTED',
        'QUEUE_REORDERED',
        'MEDICATION_REMINDER'
    ));

CREATE UNIQUE INDEX uq_notification_dedupe_key
    ON notification (dedupe_key)
    WHERE dedupe_key IS NOT NULL;

COMMENT ON COLUMN notification.dedupe_key IS
    'Idempotency key for automatic in-app notifications; NULL for manual/non-idempotent notifications.';

CREATE TABLE medication_reminder (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prescription_item_id BIGINT NOT NULL REFERENCES prescription_item (id),
    reminder_time       TIME NOT NULL,
    enabled             BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_medication_reminder_item_time UNIQUE (prescription_item_id, reminder_time)
);

CREATE INDEX idx_medication_reminder_due
    ON medication_reminder (enabled, reminder_time);

CREATE TABLE medication_reminder_occurrence (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    medication_reminder_id BIGINT NOT NULL REFERENCES medication_reminder (id),
    scheduled_at          TIMESTAMPTZ NOT NULL,
    state                 VARCHAR(12) NOT NULL DEFAULT 'PENDING'
                          CHECK (state IN ('PENDING', 'SENT', 'DONE', 'SNOOZED', 'EXPIRED')),
    snoozed_until         TIMESTAMPTZ,
    snooze_count          SMALLINT NOT NULL DEFAULT 0 CHECK (snooze_count BETWEEN 0 AND 1),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    handled_at            TIMESTAMPTZ,
    CONSTRAINT uq_medication_reminder_occurrence UNIQUE (medication_reminder_id, scheduled_at),
    CONSTRAINT ck_medication_reminder_snooze CHECK (
        (state = 'SNOOZED' AND snoozed_until IS NOT NULL AND snooze_count = 1)
        OR (state <> 'SNOOZED' AND snoozed_until IS NULL)
    )
);

CREATE INDEX idx_medication_occurrence_state_due
    ON medication_reminder_occurrence (state, scheduled_at);
CREATE INDEX idx_medication_occurrence_snooze
    ON medication_reminder_occurrence (state, snoozed_until)
    WHERE state = 'SNOOZED';

CREATE TABLE medication_reminder_attempt (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurrence_id  BIGINT NOT NULL REFERENCES medication_reminder_occurrence (id),
    attempt_no     SMALLINT NOT NULL CHECK (attempt_no BETWEEN 1 AND 2),
    notification_id BIGINT NOT NULL UNIQUE REFERENCES notification (id),
    sent_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_medication_reminder_attempt UNIQUE (occurrence_id, attempt_no)
);
