-- Màn Lễ tân (/admin/reception): chống trùng số thứ tự trong ca khám và lưu kết quả xử lý yêu cầu đặt bác sĩ.
-- Thiết kế: docs/design/reception-desk-tech-design.md

-- Hai bệnh nhân trong cùng một ca khám (shift) không bao giờ trùng số thứ tự.
CREATE UNIQUE INDEX IF NOT EXISTS uq_appointment_shift_queue
    ON appointment (shift_id, queue_number)
    WHERE queue_number IS NOT NULL;

-- Lưu lịch hẹn tạo ra, lý do từ chối và nhân viên xử lý trên yêu cầu đặt bác sĩ.
ALTER TABLE doctor_request ADD COLUMN IF NOT EXISTS appointment_id BIGINT REFERENCES appointment (id);
ALTER TABLE doctor_request ADD COLUMN IF NOT EXISTS reject_reason VARCHAR(255);
ALTER TABLE doctor_request ADD COLUMN IF NOT EXISTS handled_by_user_id BIGINT REFERENCES users (id);
ALTER TABLE doctor_request ADD COLUMN IF NOT EXISTS handled_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_doctor_request_status_date
    ON doctor_request (status, requested_date, created_at DESC);
