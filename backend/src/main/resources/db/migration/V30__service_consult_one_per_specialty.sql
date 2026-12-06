-- Bảng giá theo chuyên khoa (modify-price-list-specialty-fee): mỗi khoa tối đa một phí khám đang áp dụng.

-- AC-17: khoa đang có nhiều phí khám đang áp dụng → giữ mục mới nhất (id lớn nhất), ngừng các mục còn lại (không xóa).
-- Phải chạy trước CREATE UNIQUE INDEX, nếu không index lỗi trên dữ liệu đang trùng.
UPDATE service s
SET active = false
WHERE s.type = 'CONSULT'
  AND s.active
  AND s.specialty_id IS NOT NULL
  AND EXISTS (SELECT 1
              FROM service t
              WHERE t.type = 'CONSULT'
                AND t.active
                AND t.specialty_id = s.specialty_id
                AND t.id > s.id);

-- AC-16: mỗi khoa tối đa một phí khám đang áp dụng; specialty_id NULL (phí khám dùng chung) không bị ràng buộc.
CREATE UNIQUE INDEX uq_service_consult_specialty ON service (specialty_id)
    WHERE type = 'CONSULT' AND active AND specialty_id IS NOT NULL;
