-- Từ nay tài khoản bệnh nhân có hồ sơ đi khám ngay khi tạo (PatientService.onUserCreated).
-- Bù cho tài khoản bệnh nhân đã có từ trước mà chưa có hồ sơ: tạo từ họ tên + SĐT tài khoản, nguồn APP.
-- Tài khoản chưa có SĐT thì bỏ qua (patient.phone bắt buộc); admin tạo hồ sơ sau trong hộp thoại.

INSERT INTO patient (patient_code, owner_user_id, full_name, phone, source)
SELECT 'TMPU' || u.id, u.id, u.full_name, u.phone, 'APP'
FROM users u
JOIN roles r ON r.id = u.role_id
WHERE r.code = 'PATIENT'
  AND u.phone IS NOT NULL AND btrim(u.phone) <> ''
  AND NOT EXISTS (SELECT 1 FROM patient p WHERE p.owner_user_id = u.id);

-- Mã BN theo id như hồ sơ tạo từ ứng dụng (BN000123)
-- (lpad cắt chuỗi dài hơn 6 nên id ≥ 1.000.000 giữ nguyên, giống %06d bên Java)
UPDATE patient
SET patient_code = 'BN' || CASE WHEN id < 1000000 THEN lpad(id::text, 6, '0') ELSE id::text END
WHERE patient_code LIKE 'TMPU%';
