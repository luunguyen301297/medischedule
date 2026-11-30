-- Khu bệnh nhân (/me/*): lịch tài khoản đặt cho người khác và ngày hủy lịch.
-- Thiết kế: docs/design/patient-history-tech-design.md §1 (D1, D2)

-- Tài khoản bệnh nhân đã đặt lịch trên web (kênh WEB, cả cho mình lẫn người khác).
-- NULL với lịch cũ, khách chưa đăng nhập, lễ tân đặt hộ, vãng lai.
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS booked_by_user_id BIGINT REFERENCES users (id);

-- Thời điểm hủy (lễ tân hoặc bệnh nhân). Lịch hủy trước V23 để NULL.
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_appointment_booked_by ON appointment (booked_by_user_id)
    WHERE booked_by_user_id IS NOT NULL;
