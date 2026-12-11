-- Thêm loại thông báo QUEUE_REORDERED cho tính năng Lễ tân điều phối / đổi STT thủ công.
ALTER TABLE notification DROP CONSTRAINT IF EXISTS ck_notification_type;
ALTER TABLE notification ADD CONSTRAINT ck_notification_type
    CHECK (type IS NULL OR type IN (
        'FOLLOW_UP',
        'APPOINTMENT_RESCHEDULED',
        'APPOINTMENT_REASSIGNED',
        'APPOINTMENT_CANCELLED',
        'DOCTOR_REQUEST_SCHEDULED',
        'DOCTOR_REQUEST_REJECTED',
        'QUEUE_REORDERED'
    ));

COMMENT ON COLUMN notification.type IS 'Loại thông báo; NULL với bản ghi cũ. FOLLOW_UP, APPOINTMENT_*, DOCTOR_REQUEST_*, QUEUE_REORDERED';
