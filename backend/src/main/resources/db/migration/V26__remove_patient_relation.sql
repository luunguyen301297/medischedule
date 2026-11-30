-- Bỏ hồ sơ người thân: mỗi tài khoản tối đa một hồ sơ bệnh nhân, không còn cột quan hệ.
-- Lịch đặt hộ không có SĐT người khám: lịch chưa gắn hồ sơ, chỉ ghi họ tên; lễ tân tạo hồ sơ lúc check-in.

-- 1. Lịch của hồ sơ người thân do chủ tài khoản đặt (trước V23 chưa ghi booked_by) vẫn hiện trong "Lịch hẹn của tôi"
UPDATE appointment a
SET booked_by_user_id = p.owner_user_id
FROM patient p
WHERE a.patient_id = p.id
  AND p.relation <> 'SELF'
  AND p.owner_user_id IS NOT NULL
  AND a.booked_by_user_id IS NULL;

-- 2. Tách hồ sơ người thân thành bệnh nhân độc lập (giữ mã BN, SĐT, nguồn tạo, lịch hẹn, bệnh án)
UPDATE patient SET owner_user_id = NULL WHERE relation <> 'SELF';

-- 3. Mỗi tài khoản một hồ sơ
DROP INDEX IF EXISTS uq_patient_owner_self;
DROP INDEX IF EXISTS idx_patient_owner;
CREATE UNIQUE INDEX uq_patient_owner ON patient (owner_user_id) WHERE owner_user_id IS NOT NULL;

ALTER TABLE patient DROP COLUMN relation;

-- 4. Lịch chưa có hồ sơ: chỉ khi còn ở Đã đặt / Đã hủy / Không đến, và phải có họ tên người khám
ALTER TABLE appointment
    ALTER COLUMN patient_id DROP NOT NULL,
    ADD COLUMN patient_name VARCHAR(120);

ALTER TABLE appointment
    ADD CONSTRAINT ck_appointment_patient_or_name CHECK (patient_id IS NOT NULL OR patient_name IS NOT NULL),
    ADD CONSTRAINT ck_appointment_patient_after_booked
        CHECK (patient_id IS NOT NULL OR status IN ('BOOKED', 'CANCELLED', 'NO_SHOW'));

COMMENT ON COLUMN appointment.patient_name IS 'Họ tên người khám khi lịch chưa gắn hồ sơ (đặt hộ không SĐT)';
