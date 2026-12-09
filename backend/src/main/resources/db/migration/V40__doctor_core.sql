-- Khu bác sĩ Lô 1 (D3, D1, D2, D5): gọi số hàng đợi, nháp bệnh án/tiền sử/ký, ngoại lệ dị ứng đơn thuốc, ghi chú duyệt thay thế.

-- D3: đếm số lần gọi loa và chống gọi đồng thời 2 ca cho cùng bác sĩ
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS call_count SMALLINT NOT NULL DEFAULT 0 CHECK (call_count >= 0);
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS last_called_at TIMESTAMPTZ;

-- Dọn dữ liệu cũ/seed nếu lỡ có >1 ca IN_PROGRESS của cùng một bác sĩ (chỉ giữ ca mới nhất, trả các ca cũ về CHECKED_IN)
UPDATE appointment a
SET status = 'CHECKED_IN', started_at = NULL
WHERE a.status = 'IN_PROGRESS'
  AND a.doctor_id IS NOT NULL
  AND EXISTS (
      SELECT 1 FROM appointment b
      WHERE b.doctor_id = a.doctor_id
        AND b.status = 'IN_PROGRESS'
        AND b.id > a.id
  );

CREATE UNIQUE INDEX IF NOT EXISTS uq_appointment_doctor_in_progress
    ON appointment (doctor_id)
    WHERE status = 'IN_PROGRESS';

-- D1: cho phép lưu nháp bệnh án trước khi có chẩn đoán/triệu chứng đầy đủ; thêm tiền sử & bác sĩ ký
ALTER TABLE medical_record ALTER COLUMN symptoms DROP NOT NULL;
ALTER TABLE medical_record ALTER COLUMN diagnosis DROP NOT NULL;
ALTER TABLE medical_record ADD COLUMN IF NOT EXISTS medical_history TEXT;
ALTER TABLE medical_record ADD COLUMN IF NOT EXISTS signed_by BIGINT REFERENCES staff (id);

-- D2: ghi nhận lý do ngoại lệ dị ứng/trùng hoạt chất và chi tiết duyệt thay thế thuốc
ALTER TABLE prescription ADD COLUMN IF NOT EXISTS allergy_override_reason VARCHAR(500);

ALTER TABLE prescription_item ADD COLUMN IF NOT EXISTS substitute_note VARCHAR(500);
ALTER TABLE prescription_item ADD COLUMN IF NOT EXISTS substitute_decided_by BIGINT REFERENCES staff (id);
ALTER TABLE prescription_item ADD COLUMN IF NOT EXISTS substitute_decided_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_prescription_item_substitute_status
    ON prescription_item (substitute_status, id DESC)
    WHERE substitute_status IS NOT NULL;
