-- Thông báo trong ứng dụng (chuông khu bệnh nhân /me/*) + đánh dấu "đã nhắc tái khám" theo từng lần hẹn.
-- Thiết kế: docs/design/follow-up-reminder-tech-design.md §2. Bảng notification chưa có code nào ghi/đọc trước task này.

-- 1. Kênh IN_APP: nới cột trước rồi mới thay CHECK (TL Action Item 4)
ALTER TABLE notification ALTER COLUMN channel TYPE VARCHAR(8);
ALTER TABLE notification DROP CONSTRAINT IF EXISTS notification_channel_check;
ALTER TABLE notification ADD CONSTRAINT notification_channel_check
    CHECK (channel IN ('PUSH', 'ZALO', 'SMS', 'IN_APP'));

-- 2. Cột mới
ALTER TABLE notification
    ADD COLUMN IF NOT EXISTS type               VARCHAR(20),
    ADD COLUMN IF NOT EXISTS ref_id             BIGINT,
    ADD COLUMN IF NOT EXISTS payload            JSONB,
    ADD COLUMN IF NOT EXISTS read_at            TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS created_by_user_id BIGINT REFERENCES users (id);

ALTER TABLE notification DROP CONSTRAINT IF EXISTS ck_notification_type;
ALTER TABLE notification ADD CONSTRAINT ck_notification_type CHECK (type IS NULL OR type IN ('FOLLOW_UP'));

COMMENT ON COLUMN notification.type IS 'Loại thông báo; NULL với bản ghi cũ. FOLLOW_UP = nhắc tái khám';
COMMENT ON COLUMN notification.ref_id IS 'Id đối tượng gốc (đa hình, không FK). FOLLOW_UP: medical_record.appointment_id';
COMMENT ON COLUMN notification.payload IS 'Dữ liệu dựng nút hành động, vd {patientId, patientName, followUpDate}';
COMMENT ON COLUMN notification.read_at IS 'Thời điểm người nhận đã đọc; NULL = chưa đọc';
COMMENT ON COLUMN notification.created_by_user_id IS 'Người gửi (audit, không hiện ở giao diện)';

-- 3. Index
CREATE INDEX IF NOT EXISTS idx_notification_inbox ON notification (user_id, created_at DESC) WHERE channel = 'IN_APP';
CREATE INDEX IF NOT EXISTS idx_notification_ref ON notification (type, ref_id);
CREATE INDEX IF NOT EXISTS idx_medical_record_follow_up ON medical_record (follow_up_date)
    WHERE signed_at IS NOT NULL AND follow_up_date IS NOT NULL;
