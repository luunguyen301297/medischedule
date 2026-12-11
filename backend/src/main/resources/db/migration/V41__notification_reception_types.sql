-- Mở rộng cột type (VARCHAR(30)) và CHECK constraint bảng notification cho các thông báo từ Lễ tân.
ALTER TABLE notification ALTER COLUMN type TYPE VARCHAR(30);

ALTER TABLE notification DROP CONSTRAINT IF EXISTS ck_notification_type;
ALTER TABLE notification ADD CONSTRAINT ck_notification_type
    CHECK (type IS NULL OR type IN (
        'FOLLOW_UP',
        'APPOINTMENT_RESCHEDULED',
        'APPOINTMENT_REASSIGNED',
        'APPOINTMENT_CANCELLED',
        'DOCTOR_REQUEST_SCHEDULED',
        'DOCTOR_REQUEST_REJECTED'
    ));

COMMENT ON COLUMN notification.type IS 'Loại thông báo; NULL với bản ghi cũ. FOLLOW_UP, APPOINTMENT_*, DOCTOR_REQUEST_*';
