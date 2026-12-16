-- Khu bác sĩ Lô 3 (D6, D7): xử lý cảnh báo chỉ số mạn tính & chính sách hoa hồng mặc định.

ALTER TABLE health_measurement ADD COLUMN IF NOT EXISTS alert_action VARCHAR(24);
ALTER TABLE health_measurement ADD COLUMN IF NOT EXISTS alert_note VARCHAR(500);
ALTER TABLE health_measurement ADD COLUMN IF NOT EXISTS alert_handled_by BIGINT REFERENCES staff (id);

ALTER TABLE health_measurement DROP CONSTRAINT IF EXISTS ck_health_measurement_alert_action;
ALTER TABLE health_measurement ADD CONSTRAINT ck_health_measurement_alert_action
    CHECK (alert_action IS NULL OR alert_action IN ('CONTACTED', 'FOLLOW_UP_BOOKED'));

INSERT INTO commission_policy (effective_from, per_visit_amount, consult_percent, designation_bonus)
VALUES (DATE '2026-01-01', 50000, 10.00, 30000)
ON CONFLICT (effective_from) DO NOTHING;
