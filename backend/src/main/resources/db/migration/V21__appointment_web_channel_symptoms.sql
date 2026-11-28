-- Đặt lịch từ trang chủ. Thiết kế: docs/design/web-booking-tech-design.md
-- Kênh WEB = bệnh nhân có tài khoản đặt trên web (GUEST = khách chưa đăng nhập).
ALTER TABLE appointment DROP CONSTRAINT IF EXISTS ck_appointment_channel;
ALTER TABLE appointment ADD CONSTRAINT ck_appointment_channel
    CHECK (channel IN ('APP', 'GUEST', 'AI', 'WALK_IN', 'STAFF', 'WEB'));

-- Triệu chứng khách mô tả khi đặt; NULL = không có.
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS symptoms VARCHAR(500);
