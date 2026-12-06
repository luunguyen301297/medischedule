-- Dữ liệu mẫu cho khu bệnh nhân (Lịch hẹn của tôi, Lịch sử khám, Hồ sơ khám) khi chưa có màn bác sĩ nhập bệnh án
-- (AC-38). Thiết kế: docs/design/patient-history-tech-design.md §1, TL Action Item 5.
--
-- Lưu ý:
-- - Migration này chạy ở MỌI môi trường (nằm trong db/migration). Chỉ tạo MỘT tài khoản vai trò PATIENT, email miền
--   example.com (không gửi được thư); không tạo tài khoản nhân viên.
-- - Mật khẩu: giống V9, bcrypt của chuỗi ngẫu nhiên không lưu ở đâu → không đăng nhập được bằng mật khẩu. Môi trường
--   dev/QA muốn đăng nhập thì đặt lại password_hash trên DB đó (hoặc dùng "Quên mật khẩu").
-- - Ngày lịch tính theo CURRENT_DATE lúc chạy migration: hai lịch "Đã đặt" về sau sẽ thành lịch quá khứ vẫn ở trạng thái
--   Đã đặt — chấp nhận (dữ liệu mẫu).
-- - Lượt khám có bác sĩ dùng bác sĩ đầu tiên có phòng cùng chuyên khoa. DB mới (CI, qa_*) chạy V24 trước seed
--   R__seed_dev_data nên chưa có phòng: khi đó lấy bác sĩ hoạt động có chuyên khoa (V9 đã tạo), chưa có thì tạo MỘT tài
--   khoản bác sĩ mẫu (role DOCTOR, email example.com, mật khẩu như V9 — không đăng nhập được) + staff; rồi tạo phòng mẫu
--   "Phòng mẫu V24" cho chuyên khoa đó. Chỉ chạy khi tài khoản bệnh nhân mẫu chưa có (cùng khối idempotent).
-- - File kết quả mẫu trỏ object MinIO không tồn tại: API file trả 404 FILE_NOT_FOUND (cố ý).
-- - Chạy lại không trùng: tài khoản mẫu đã có thì bỏ qua cả khối; dịch vụ / thuốc mẫu chèn theo tên nếu chưa có.

-- Lịch mẫu: một hàm tạm cho mỗi lượt (pg_temp tự xóa khi hết phiên).
CREATE FUNCTION pg_temp.mock_appointment(p_code TEXT, p_patient BIGINT, p_phone TEXT, p_date DATE, p_ws BIGINT,
                                         p_ws_start TIME, p_ws_end TIME, p_staff BIGINT, p_room BIGINT,
                                         p_specialty BIGINT, p_slot INT, p_status TEXT, p_channel TEXT,
                                         p_booked_by BIGINT)
    RETURNS BIGINT LANGUAGE plpgsql AS
$$
DECLARE
    v_shift BIGINT;
    v_start TIMESTAMPTZ;
    v_id    BIGINT;
BEGIN
    IF p_staff IS NOT NULL THEN
        INSERT INTO shift (doctor_id, room_id, work_date, start_time, end_time, slot_minutes, max_patients,
                           work_shift_id)
        VALUES (p_staff, p_room, p_date, p_ws_start, p_ws_end, p_slot, 18, p_ws)
        ON CONFLICT DO NOTHING;
        SELECT id, (work_date + start_time + make_interval(mins => slot_minutes * 4)) AT TIME ZONE 'Asia/Ho_Chi_Minh'
        INTO v_shift, v_start
        FROM shift
        WHERE doctor_id = p_staff AND work_date = p_date AND (work_shift_id = p_ws OR start_time = p_ws_start)
        ORDER BY (work_shift_id = p_ws) DESC NULLS LAST
        LIMIT 1;
    END IF;

    INSERT INTO appointment (booking_code, patient_id, booker_phone, visit_date, work_shift_id, specialty_id,
                             shift_id, doctor_id, start_at, is_designated, designation_fee, channel, status,
                             queue_number, checked_in_at, booked_by_user_id, symptoms, created_at)
    VALUES (p_code, p_patient, p_phone, p_date, p_ws, p_specialty,
            v_shift, CASE WHEN v_shift IS NULL THEN NULL ELSE p_staff END, v_start,
            v_shift IS NOT NULL AND p_channel = 'WEB', CASE WHEN v_shift IS NOT NULL AND p_channel = 'WEB' THEN 100000 ELSE 0 END,
            p_channel, p_status,
            CASE WHEN p_status IN ('DONE', 'CHECKED_IN', 'IN_PROGRESS') AND v_shift IS NOT NULL THEN 1 END,
            CASE WHEN p_status IN ('DONE', 'CHECKED_IN', 'IN_PROGRESS') THEN COALESCE(v_start, p_date + p_ws_start) - interval '20 minutes' END,
            p_booked_by, 'Mệt mỏi, ho kéo dài', LEAST((p_date - 3) + time '20:00', now() - interval '1 hour'))
    ON CONFLICT DO NOTHING
    RETURNING id INTO v_id;
    RETURN v_id;
END;
$$;

INSERT INTO service (name, type, price)
SELECT v.name, 'LAB', v.price
FROM (VALUES ('Công thức máu', 120000), ('Sinh hóa máu', 180000), ('X-quang ngực thẳng', 150000)) AS v(name, price)
WHERE NOT EXISTS (SELECT 1 FROM service s WHERE s.name = v.name);

INSERT INTO drug (name, active_ingredient, unit, sale_price)
SELECT v.name, v.ingredient, v.unit, v.price
FROM (VALUES ('Paracetamol 500mg', 'Paracetamol', 'Viên nén', 1000),
             ('Amoxicillin 500mg', 'Amoxicillin', 'Viên nang', 2500),
             ('Moxilen 500mg', 'Amoxicillin', 'Viên nang', 3000),
             ('Loratadin 10mg', 'Loratadin', 'Viên nén', 1500),
             ('Acetylcystein 200mg', 'Acetylcystein', 'Gói bột', 2000),
             ('Mucosolvan 30mg', 'Ambroxol', 'Viên nén', 2200)) AS v(name, ingredient, unit, price)
WHERE NOT EXISTS (SELECT 1 FROM drug d WHERE d.name = v.name);

DO
$$
DECLARE
    c_email    CONSTANT TEXT := 'benhnhan.mau@example.com';
    c_phone    CONSTANT TEXT := '0999024001';
    c_other    CONSTANT TEXT := '0999024002';
    v_user     BIGINT;
    v_self     BIGINT;
    v_child    BIGINT;
    v_other    BIGINT;
    v_ws       BIGINT;
    v_ws_start TIME;
    v_ws_end   TIME;
    v_staff    BIGINT;
    v_room     BIGINT;
    v_spec     BIGINT;
    v_slot     INT := 15;
    v_a1       BIGINT;
    v_a2       BIGINT;
    v_a3       BIGINT;
    v_a4       BIGINT;
    v_a        BIGINT;
    v_rx       BIGINT;
    v_doc_user BIGINT;
BEGIN
    IF EXISTS (SELECT 1 FROM users WHERE email = c_email) THEN
        RETURN;
    END IF;

    SELECT id, start_time, end_time INTO v_ws, v_ws_start, v_ws_end
    FROM work_shift WHERE active ORDER BY start_time LIMIT 1;
    IF v_ws IS NULL THEN
        RAISE NOTICE 'V24: chưa có buổi khám nào, bỏ qua dữ liệu mẫu';
        RETURN;
    END IF;

    -- Bác sĩ + phòng: có sẵn thì dùng (DB dev đã có seed)
    SELECT s.id, r.id, s.specialty_id INTO v_staff, v_room, v_spec
    FROM staff s
    JOIN users u ON u.id = s.user_id AND u.enabled
    JOIN roles ro ON ro.id = u.role_id AND ro.code = 'DOCTOR'
    JOIN specialty sp ON sp.id = s.specialty_id AND sp.active
    JOIN room r ON r.specialty_id = s.specialty_id AND r.active
    WHERE s.active
    ORDER BY s.id, r.id
    LIMIT 1;

    IF v_staff IS NULL THEN
        -- Chưa có bác sĩ nào có phòng: lấy bác sĩ hoạt động có chuyên khoa, chưa có thì tạo bác sĩ mẫu
        SELECT s.id, s.specialty_id INTO v_staff, v_spec
        FROM staff s
        JOIN users u ON u.id = s.user_id AND u.enabled
        JOIN roles ro ON ro.id = u.role_id AND ro.code = 'DOCTOR'
        JOIN specialty sp ON sp.id = s.specialty_id AND sp.active
        WHERE s.active
        ORDER BY s.id
        LIMIT 1;
        IF v_staff IS NULL THEN
            SELECT id INTO v_spec FROM specialty WHERE active ORDER BY id LIMIT 1;
            IF v_spec IS NOT NULL THEN
                INSERT INTO users (email, password_hash, full_name, role_id)
                VALUES ('bacsi.mau.v24@example.com', '$2b$10$rpxBBDJh6GlGn2lhMWZmyOYTNoSrmuipH.5PUhtEnRJOo8y7tYfga',
                        'BS. Mẫu Khu Bệnh Nhân', (SELECT id FROM roles WHERE code = 'DOCTOR'))
                ON CONFLICT (email) DO NOTHING;
                SELECT id INTO v_doc_user FROM users WHERE email = 'bacsi.mau.v24@example.com';
                INSERT INTO staff (user_id, full_name, specialty_id)
                VALUES (v_doc_user, 'BS. Mẫu Khu Bệnh Nhân', v_spec)
                ON CONFLICT (user_id) DO UPDATE SET specialty_id = EXCLUDED.specialty_id, active = TRUE;
                SELECT id INTO v_staff FROM staff WHERE user_id = v_doc_user;
            END IF;
        END IF;
        IF v_staff IS NOT NULL THEN
            INSERT INTO room (name, specialty_id) VALUES ('Phòng mẫu V24', v_spec) ON CONFLICT DO NOTHING;
            SELECT id INTO v_room FROM room WHERE lower(name) = lower('Phòng mẫu V24');
            UPDATE room SET specialty_id = v_spec, active = TRUE WHERE id = v_room;
        END IF;
    END IF;

    IF v_spec IS NULL THEN
        SELECT id INTO v_spec FROM specialty WHERE active ORDER BY id LIMIT 1;
    END IF;
    SELECT COALESCE(slot_minutes, 15) INTO v_slot FROM specialty WHERE id = v_spec;
    v_slot := COALESCE(v_slot, 15);

    -- Tài khoản + hồ sơ bản thân + hồ sơ con + người ngoài tài khoản được đặt hộ
    INSERT INTO users (email, password_hash, full_name, phone, role_id)
    VALUES (c_email, '$2b$10$rpxBBDJh6GlGn2lhMWZmyOYTNoSrmuipH.5PUhtEnRJOo8y7tYfga', 'Nguyễn Thị Mẫu',
            CASE WHEN EXISTS (SELECT 1 FROM users WHERE phone = c_phone) THEN NULL ELSE c_phone END,
            (SELECT id FROM roles WHERE code = 'PATIENT'))
    RETURNING id INTO v_user;

    INSERT INTO patient (patient_code, owner_user_id, relation, full_name, date_of_birth, gender, phone, address,
                         bhyt_number, bhyt_valid_to, bhyt_rate, allergy_note, source)
    VALUES ('TMP-V24-SELF', v_user, 'SELF', 'Nguyễn Thị Mẫu', DATE '1988-04-12', 'Nữ', c_phone, 'Hà Nội',
            'DN4010123456789', CURRENT_DATE + 180, 80, 'Dị ứng Penicillin (nổi mẩn)', 'APP')
    RETURNING id INTO v_self;
    UPDATE patient SET patient_code = 'BN' || lpad(id::text, 6, '0') WHERE id = v_self;

    INSERT INTO patient (patient_code, owner_user_id, relation, full_name, date_of_birth, gender, phone,
                         bhyt_number, bhyt_valid_to, bhyt_rate, source)
    VALUES ('TMP-V24-CHILD', v_user, 'CHILD', 'Trần Minh Bé', DATE '2018-09-03', 'Nam', c_phone,
            'TE1010123456789', CURRENT_DATE - 30, 100, 'APP')
    RETURNING id INTO v_child;
    UPDATE patient SET patient_code = 'BN' || lpad(id::text, 6, '0') WHERE id = v_child;

    INSERT INTO patient (patient_code, relation, full_name, phone, source)
    VALUES ('TMP-V24-OTHER', 'SELF', 'Lê Văn Hộ', c_other, 'GUEST')
    RETURNING id INTO v_other;
    UPDATE patient SET patient_code = 'BN' || lpad(id::text, 6, '0') WHERE id = v_other;

    -- 1) Đã khám, đã ký: 2 xét nghiệm có chỉ số (cao / thấp / bình thường / không khoảng) + 1 X-quang có file,
    --    1 chỉ định đã hủy (không hiện); đơn đã phát, 1 dòng thay thế đã duyệt.
    v_a1 := pg_temp.mock_appointment('MAU24AAA', v_self, c_phone, CURRENT_DATE - 300, v_ws, v_ws_start, v_ws_end,
                                     v_staff, v_room, v_spec, v_slot, 'DONE', 'WEB', v_user);
    IF v_a1 IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, icd10_code, diagnosis, advice,
                                    follow_up_date, signed_at)
        VALUES (v_a1, 'Sốt 38.5°C hai ngày, ho có đờm, đau họng',
                '{"bp": "120/80", "pulse": 92, "temp": 38.4, "spo2": 97, "weight": 52}', 'J20.9',
                'Viêm phế quản cấp', 'Uống nhiều nước, nghỉ ngơi. Tái khám nếu sốt trên 3 ngày.',
                CURRENT_DATE - 293, (CURRENT_DATE - 300) + time '10:30');
        INSERT INTO lab_order (appointment_id, service_id, status, result_text, result_values, result_at)
        VALUES (v_a1, (SELECT id FROM service WHERE name = 'Công thức máu' ORDER BY id LIMIT 1), 'DONE',
                'Bạch cầu tăng nhẹ, tiểu cầu giảm nhẹ',
                '[{"code": "WBC", "value": 11.2, "unit": "G/L", "ref_low": 4, "ref_high": 10},
                  {"code": "HGB", "value": 135, "unit": "g/L", "ref_low": 120, "ref_high": 160},
                  {"code": "PLT", "value": 140, "unit": "G/L", "ref_low": 150, "ref_high": 400},
                  {"code": "Nhóm máu", "value": "O+", "unit": null}]',
                (CURRENT_DATE - 300) + time '09:40'),
               (v_a1, (SELECT id FROM service WHERE name = 'Sinh hóa máu' ORDER BY id LIMIT 1), 'DONE',
                'CRP tăng',
                '[{"code": "CRP", "value": 18, "unit": "mg/L", "ref_high": 5},
                  {"code": "Glucose", "value": 5.4, "unit": "mmol/L", "ref_low": 3.9, "ref_high": 6.4}]',
                (CURRENT_DATE - 300) + time '09:50');
        INSERT INTO lab_order (appointment_id, service_id, status, result_text, result_file_key, result_at)
        VALUES (v_a1, (SELECT id FROM service WHERE name = 'X-quang ngực thẳng' ORDER BY id LIMIT 1), 'DONE',
                'Rốn phổi hai bên đậm, không thấy tổn thương nhu mô', 'lab-results/mau/xquang-nguc-v24.png',
                (CURRENT_DATE - 300) + time '10:00');
        INSERT INTO lab_order (appointment_id, service_id, status)
        VALUES (v_a1, (SELECT id FROM service WHERE name = 'Sinh hóa máu' ORDER BY id LIMIT 1), 'CANCELLED');

        INSERT INTO prescription (appointment_id, national_rx_code, status, signed_at, dispensed_at)
        VALUES (v_a1, 'MAU24RX0001', 'DISPENSED', (CURRENT_DATE - 300) + time '10:30',
                (CURRENT_DATE - 300) + time '11:00')
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_rx;
        IF v_rx IS NOT NULL THEN
            INSERT INTO prescription_item (prescription_id, drug_id, quantity, dosage, days, substitute_drug_id,
                                           substitute_status)
            VALUES (v_rx, (SELECT id FROM drug WHERE name = 'Amoxicillin 500mg' ORDER BY id LIMIT 1), 14,
                    'Sáng 1 viên, tối 1 viên sau ăn', 7,
                    (SELECT id FROM drug WHERE name = 'Moxilen 500mg' ORDER BY id LIMIT 1), 'APPROVED'),
                   (v_rx, (SELECT id FROM drug WHERE name = 'Paracetamol 500mg' ORDER BY id LIMIT 1), 10,
                    'Uống 1 viên khi sốt trên 38.5°C, cách nhau ít nhất 4 giờ', 5, NULL, NULL),
                   (v_rx, (SELECT id FROM drug WHERE name = 'Acetylcystein 200mg' ORDER BY id LIMIT 1), 15,
                    'Ngày 3 gói, pha nước ấm', 5, NULL, NULL);
        END IF;
    END IF;

    -- 2) Đã khám, đã ký: không xét nghiệm, đơn đã ký (chưa phát), 1 dòng thay thế đang chờ (hiện thuốc gốc).
    v_a2 := pg_temp.mock_appointment('MAU24AAB', v_self, c_phone, CURRENT_DATE - 120, v_ws, v_ws_start, v_ws_end,
                                     v_staff, v_room, v_spec, v_slot, 'DONE', 'STAFF', NULL);
    IF v_a2 IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, icd10_code, diagnosis, advice, signed_at)
        VALUES (v_a2, 'Hắt hơi, sổ mũi, ngứa mắt khi thay đổi thời tiết', '{"bp": "118/76", "pulse": 78}',
                'J30.4', 'Viêm mũi dị ứng', 'Tránh bụi, lông thú. Đeo khẩu trang khi ra đường.',
                (CURRENT_DATE - 120) + time '09:15');
        v_rx := NULL;
        INSERT INTO prescription (appointment_id, national_rx_code, status, signed_at)
        VALUES (v_a2, 'MAU24RX0002', 'SIGNED', (CURRENT_DATE - 120) + time '09:15')
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_rx;
        IF v_rx IS NOT NULL THEN
            INSERT INTO prescription_item (prescription_id, drug_id, quantity, dosage, days, substitute_drug_id,
                                           substitute_status)
            VALUES (v_rx, (SELECT id FROM drug WHERE name = 'Loratadin 10mg' ORDER BY id LIMIT 1), 10,
                    'Tối 1 viên', 10, NULL, NULL),
                   (v_rx, (SELECT id FROM drug WHERE name = 'Acetylcystein 200mg' ORDER BY id LIMIT 1), 10,
                    'Sáng 1 gói, tối 1 gói', 5,
                    (SELECT id FROM drug WHERE name = 'Mucosolvan 30mg' ORDER BY id LIMIT 1), 'PENDING');
        END IF;
    END IF;

    -- 3) Đã khám, đã ký: không xét nghiệm, không kê đơn, không lời dặn, có hẹn tái khám tương lai chưa đặt lịch.
    v_a3 := pg_temp.mock_appointment('MAU24AAC', v_self, c_phone, CURRENT_DATE - 30, v_ws, v_ws_start, v_ws_end,
                                     v_staff, v_room, v_spec, v_slot, 'DONE', 'WALK_IN', NULL);
    IF v_a3 IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, icd10_code, diagnosis, follow_up_date,
                                    signed_at)
        VALUES (v_a3, 'Khám lại sau điều trị viêm mũi dị ứng', NULL, 'Z09', 'Ổn định sau điều trị',
                CURRENT_DATE + 60, (CURRENT_DATE - 30) + time '08:45');
    END IF;

    -- 4) Đã khám nhưng bệnh án chưa ký: không hiện ở Lịch sử khám.
    v_a4 := pg_temp.mock_appointment('MAU24AAD', v_self, c_phone, CURRENT_DATE - 10, v_ws, v_ws_start, v_ws_end,
                                     v_staff, v_room, v_spec, v_slot, 'DONE', 'WEB', v_user);
    IF v_a4 IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, diagnosis)
        VALUES (v_a4, 'Đau đầu', 'Đang chờ kết quả');
    END IF;

    -- 5) Vắng mặt, 6) Đã hủy (lý do + ngày hủy)
    v_a := pg_temp.mock_appointment('MAU24AAE', v_self, c_phone, CURRENT_DATE - 45, v_ws, v_ws_start, v_ws_end,
                                    NULL, NULL, v_spec, v_slot, 'NO_SHOW', 'WEB', v_user);
    v_a := pg_temp.mock_appointment('MAU24AAF', v_child, c_phone, CURRENT_DATE - 20, v_ws, v_ws_start, v_ws_end,
                                    NULL, NULL, v_spec, v_slot, 'CANCELLED', 'WEB', v_user);
    UPDATE appointment SET cancel_reason = 'Bận việc đột xuất', cancelled_at = (CURRENT_DATE - 22) + time '19:30'
    WHERE id = v_a;

    -- 7) Sắp tới: hồ sơ con, chưa xếp bác sĩ. 8) Sắp tới: người ngoài tài khoản, tài khoản đặt hộ, chỉ định bác sĩ.
    v_a := pg_temp.mock_appointment('MAU24AAG', v_child, c_phone, CURRENT_DATE + 3, v_ws, v_ws_start, v_ws_end,
                                    NULL, NULL, v_spec, v_slot, 'BOOKED', 'WEB', v_user);
    v_a := pg_temp.mock_appointment('MAU24AAH', v_other, c_other, CURRENT_DATE + 5, v_ws, v_ws_start, v_ws_end,
                                    v_staff, v_room, v_spec, v_slot, 'BOOKED', 'WEB', v_user);
END;
$$;

DROP FUNCTION pg_temp.mock_appointment(TEXT, BIGINT, TEXT, DATE, BIGINT, TIME, TIME, BIGINT, BIGINT, BIGINT, INT, TEXT,
                                       TEXT, BIGINT);
