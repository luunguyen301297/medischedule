-- Phân hệ Nhân viên Xét nghiệm (LAB_TECH): tiếp nhận chỉ định từ Bác sĩ và trả kết quả xét nghiệm.

INSERT INTO roles (id, code, name)
SELECT COALESCE(MAX(id), 0) + 1, 'LAB_TECH', 'Kỹ thuật viên xét nghiệm'
FROM roles
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE code = 'LAB_TECH');

ALTER TABLE lab_order ALTER COLUMN status TYPE VARCHAR(16);
ALTER TABLE lab_order DROP CONSTRAINT IF EXISTS lab_order_status_check;
ALTER TABLE lab_order DROP CONSTRAINT IF EXISTS ck_lab_order_status;
ALTER TABLE lab_order ADD CONSTRAINT ck_lab_order_status
    CHECK (status IN ('ORDERED', 'IN_PROGRESS', 'DONE', 'CANCELLED'));

ALTER TABLE lab_order ADD COLUMN IF NOT EXISTS received_at TIMESTAMPTZ;
ALTER TABLE lab_order ADD COLUMN IF NOT EXISTS performed_by BIGINT REFERENCES users (id);

CREATE INDEX IF NOT EXISTS idx_lab_order_status_id
    ON lab_order (status, id DESC);
