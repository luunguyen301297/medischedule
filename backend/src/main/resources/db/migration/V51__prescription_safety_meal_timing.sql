-- Rà soát đơn thuốc (quy tắc + AI), cách uống theo bữa ăn, giờ ăn của bệnh nhân.
-- Đơn cũ: các cột mới để NULL, hoạt động như trước.

ALTER TABLE prescription
    ADD COLUMN ai_review_status      VARCHAR(8) CHECK (ai_review_status IN ('PENDING', 'DONE', 'FAILED')),
    ADD COLUMN ai_review_fingerprint VARCHAR(64),
    ADD COLUMN ai_review_findings    JSONB,
    ADD COLUMN ai_review_model       VARCHAR(100),
    ADD COLUMN ai_review_requested_at TIMESTAMPTZ,
    ADD COLUMN ai_review_finished_at TIMESTAMPTZ,
    ADD COLUMN signed_warnings       JSONB,
    ADD COLUMN signed_without_ai     BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN prescription.ai_review_fingerprint IS 'SHA-256 của dòng thuốc + ghi chú dị ứng được AI soát; đơn đổi thì kết quả cũ không còn dùng';
COMMENT ON COLUMN prescription.signed_warnings IS 'Cảnh báo tại lúc ký; NULL = đơn ký trước tính năng này';
COMMENT ON COLUMN prescription.signed_without_ai IS 'TRUE = bác sĩ xác nhận ký khi AI chưa soát xong';

ALTER TABLE prescription_item
    ADD COLUMN intake_slots       VARCHAR(40),
    ADD COLUMN meal_relation      VARCHAR(12) CHECK (meal_relation IN ('BEFORE_MEAL', 'WITH_MEAL', 'AFTER_MEAL', 'ANY')),
    ADD COLUMN meal_offset_minutes SMALLINT CHECK (meal_offset_minutes BETWEEN 0 AND 120),
    ADD CONSTRAINT ck_prescription_item_intake CHECK (
        (intake_slots IS NULL AND meal_relation IS NULL AND meal_offset_minutes IS NULL)
        OR (intake_slots IS NOT NULL AND meal_relation IS NOT NULL AND meal_offset_minutes IS NOT NULL));

COMMENT ON COLUMN prescription_item.intake_slots IS 'Buổi uống, cách nhau dấu phẩy: MORNING, NOON, EVENING, BEDTIME';

CREATE TABLE patient_meal_time (
    user_id    BIGINT      PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    breakfast  TIME        NOT NULL,
    lunch      TIME        NOT NULL,
    dinner     TIME        NOT NULL,
    bedtime    TIME        NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (breakfast < lunch AND lunch < dinner AND dinner < bedtime)
);
