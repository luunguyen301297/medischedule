-- Mở rộng loại thông báo in-app cho Lễ tân và Bác sĩ.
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
        'MEDICATION_REMINDER',
        'APPOINTMENT_CREATED',
        'DOCTOR_REQUEST_CREATED',
        'DOCTOR_VISIT_COMPLETED',
        'PATIENT_CHECKED_IN',
        'LAB_RESULT_READY'
    ));

COMMENT ON COLUMN notification.type IS 'Loại thông báo; NULL với bản ghi cũ.';
