-- Bổ sung dấu vết Lễ tân gọi điện / xác nhận lịch đặt trước và loại thông báo APPOINTMENT_CONFIRMED.
ALTER TABLE appointment
    ADD COLUMN IF NOT EXISTS confirmed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS confirmed_by_user_id BIGINT REFERENCES users(id),
    ADD COLUMN IF NOT EXISTS confirm_note VARCHAR(255);

ALTER TABLE notification DROP CONSTRAINT IF EXISTS ck_notification_type;
ALTER TABLE notification ADD CONSTRAINT ck_notification_type
    CHECK (type IS NULL OR type IN (
        'FOLLOW_UP',
        'APPOINTMENT_RESCHEDULED',
        'APPOINTMENT_REASSIGNED',
        'APPOINTMENT_CANCELLED',
        'APPOINTMENT_CONFIRMED',
        'DOCTOR_REQUEST_SCHEDULED',
        'DOCTOR_REQUEST_REJECTED',
        'QUEUE_REORDERED',
        'MEDICATION_REMINDER',
        'APPOINTMENT_CREATED',
        'DOCTOR_REQUEST_CREATED',
        'DOCTOR_VISIT_COMPLETED',
        'PATIENT_CHECKED_IN',
        'LAB_RESULT_READY'
    ));
