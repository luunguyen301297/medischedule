-- Khu bác sĩ Lô 2 (D0-A, D0-B, D4):
--   1. Xác thực 2 lớp TOTP (RFC 6238), kích hoạt lần đầu bằng mã 1 lần + cam kết bảo mật, ghi nhớ thiết bị 30 ngày & khôi phục 2FA.
--   2. Lịch trực cá nhân, đăng ký đổi ca (SWAP: sang ca trống / hoán đổi bác sĩ) và báo bận đột xuất (UNAVAILABLE -> Lễ tân R3).

-- ============ 1. Mở rộng bảng users (D0-A, D0-B) ============
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_secret VARCHAR(128);
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_pending_secret VARCHAR(128);
ALTER TABLE users ADD COLUMN IF NOT EXISTS activation_required BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS activation_code_hash VARCHAR(128);
ALTER TABLE users ADD COLUMN IF NOT EXISTS activation_expires_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN IF NOT EXISTS confidentiality_accepted_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_totp_step BIGINT;

-- ============ 2. Thiết bị tin cậy 30 ngày (D0-A) ============
CREATE TABLE IF NOT EXISTS trusted_device (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash    VARCHAR(64)  NOT NULL UNIQUE,
    device_label  VARCHAR(160),
    expires_at    TIMESTAMPTZ  NOT NULL,
    last_used_at  TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_trusted_device_user ON trusted_device (user_id, expires_at);

-- ============ 3. Yêu cầu khôi phục mật khẩu / mất thiết bị 2FA bác sĩ (D0-A) ============
CREATE TABLE IF NOT EXISTS doctor_recovery_request (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    login_input   VARCHAR(120) NOT NULL,
    reason        VARCHAR(500) NOT NULL,
    status        VARCHAR(16)  NOT NULL DEFAULT 'PENDING'
                  CHECK (status IN ('PENDING', 'RESOLVED', 'DISMISSED')),
    handled_by    BIGINT       REFERENCES users (id),
    handled_note  VARCHAR(500),
    handled_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_doctor_recovery_status
    ON doctor_recovery_request (status, created_at DESC);

-- ============ 4. Mở rộng bảng shift_request cho đổi ca SWAP & báo bận UNAVAILABLE (D4) ============
-- Ca khám (bảng shift) chỉ sinh lười khi có lịch hẹn đầu tiên; bác sĩ vẫn đổi ca / báo bận trên phân ca work_assignment
ALTER TABLE shift_request ALTER COLUMN shift_id DROP NOT NULL;

ALTER TABLE shift_request ADD COLUMN IF NOT EXISTS work_date DATE;
ALTER TABLE shift_request ADD COLUMN IF NOT EXISTS work_shift_id BIGINT REFERENCES work_shift (id);
ALTER TABLE shift_request ADD COLUMN IF NOT EXISTS target_work_date DATE;
ALTER TABLE shift_request ADD COLUMN IF NOT EXISTS target_work_shift_id BIGINT REFERENCES work_shift (id);
ALTER TABLE shift_request ADD COLUMN IF NOT EXISTS target_doctor_id BIGINT REFERENCES staff (id);
ALTER TABLE shift_request ADD COLUMN IF NOT EXISTS decision_note VARCHAR(500);
ALTER TABLE shift_request ADD COLUMN IF NOT EXISTS handled_by_user_id BIGINT REFERENCES users (id);
ALTER TABLE shift_request ADD COLUMN IF NOT EXISTS handled_at TIMESTAMPTZ;

-- Bù dữ liệu từ shift cho dòng cũ (nếu có) trước khi đặt NOT NULL trên work_date
UPDATE shift_request sr
SET work_date = s.work_date,
    work_shift_id = COALESCE(sr.work_shift_id, s.work_shift_id)
FROM shift s
WHERE sr.shift_id = s.id
  AND sr.work_date IS NULL;

UPDATE shift_request
SET work_date = CURRENT_DATE
WHERE work_date IS NULL;

ALTER TABLE shift_request ALTER COLUMN work_date SET NOT NULL;

ALTER TABLE shift_request DROP CONSTRAINT IF EXISTS shift_request_status_check;
ALTER TABLE shift_request DROP CONSTRAINT IF EXISTS ck_shift_request_status;
ALTER TABLE shift_request ADD CONSTRAINT ck_shift_request_status
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'HANDLED', 'CANCELLED'));

-- Một bác sĩ tại một buổi trực chỉ có tối đa 1 yêu cầu đang chờ xử lý (PENDING)
CREATE UNIQUE INDEX IF NOT EXISTS uq_shift_request_pending
    ON shift_request (doctor_id, work_date, work_shift_id)
    WHERE status = 'PENDING';

CREATE INDEX IF NOT EXISTS idx_shift_request_date_status
    ON shift_request (work_date, work_shift_id, status);

CREATE INDEX IF NOT EXISTS idx_shift_request_doctor_created
    ON shift_request (doctor_id, created_at DESC);
