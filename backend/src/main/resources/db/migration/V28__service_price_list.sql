-- Bảng giá (price-list): mỗi chuyên khoa tối đa một phí chỉ định bác sĩ đang áp dụng (AC-07), kèm dữ liệu mẫu.

CREATE UNIQUE INDEX uq_service_designation_fee_specialty ON service (specialty_id)
    WHERE type = 'DESIGNATION_FEE' AND active;

CREATE INDEX idx_service_type_specialty ON service (type, specialty_id);

-- Dữ liệu mẫu (idempotent): phí khám và phí chỉ định bác sĩ cho mỗi chuyên khoa đang hoạt động
INSERT INTO service (name, type, specialty_id, price)
SELECT 'Phí khám ' || sp.name, 'CONSULT', sp.id, 150000
FROM specialty sp
WHERE sp.active
  AND NOT EXISTS (SELECT 1 FROM service s WHERE s.type = 'CONSULT' AND s.specialty_id = sp.id);

INSERT INTO service (name, type, specialty_id, price)
SELECT 'Phí chỉ định bác sĩ ' || sp.name, 'DESIGNATION_FEE', sp.id, 100000
FROM specialty sp
WHERE sp.active
  AND NOT EXISTS (SELECT 1 FROM service s WHERE s.type = 'DESIGNATION_FEE' AND s.specialty_id = sp.id);
