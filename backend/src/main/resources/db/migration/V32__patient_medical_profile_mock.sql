-- Dữ liệu mẫu cho tab "Hồ sơ bệnh án" (tổng hợp chẩn đoán / thuốc / xét nghiệm / sinh hiệu có biểu đồ).
-- Spec: docs/tasks/patient-medical-profile-ba-spec.md AC-23, AC-24, GĐ-08, GĐ-09. Thiết kế: §4.
--
-- CẢNH BÁO (GĐ-09): đây là TÀI KHOẢN BỆNH NHÂN TEST CHÍNH, SĐT 0396777333, mật khẩu 12345678 (bcrypt bên dưới). Migration
-- chạy ở MỌI môi trường có Flyway, kể cả production nếu sau này deploy: trước khi lên production phải xoá hoặc khoá
-- tài khoản này (migration mới), không để mật khẩu ai cũng biết.
--
-- - Tài khoản SĐT 0396777333 đã có (tự đăng ký) → dùng lại, đặt mật khẩu 12345678, chỉ bổ sung trường hồ sơ đang trống.
--   Chưa có → tạo tài khoản PATIENT + hồ sơ.
-- - 5 lượt khám DONE đã ký ở tối đa 3 chuyên khoa (bác sĩ có phòng); 1 lượt DONE bệnh án chưa ký (không hiện, AC-21).
--   Chỉ số Glucose / HbA1c / Cholesterol đo 3 lần (có lần vượt khoảng), sinh hiệu ở 5 lượt.
-- - Ngày tính theo CURRENT_DATE lúc chạy. Chạy lại không trùng: booking_code cố định MOCKMP01…06 (UNIQUE).
-- - Không có bác sĩ nào có phòng (DB trống) → bỏ qua phần lượt khám, vẫn tạo tài khoản.

CREATE FUNCTION pg_temp.mp_appointment(p_code TEXT, p_patient BIGINT, p_phone TEXT, p_date DATE, p_ws BIGINT,
                                       p_ws_start TIME, p_ws_end TIME, p_staff BIGINT, p_room BIGINT,
                                       p_specialty BIGINT, p_slot INT, p_user BIGINT, p_symptoms TEXT)
    RETURNS BIGINT LANGUAGE plpgsql AS
$$
DECLARE
    v_shift BIGINT;
    v_start TIMESTAMPTZ;
    v_id    BIGINT;
BEGIN
    INSERT INTO shift (doctor_id, room_id, work_date, start_time, end_time, slot_minutes, max_patients, work_shift_id)
    VALUES (p_staff, p_room, p_date, p_ws_start, p_ws_end, p_slot, 18, p_ws)
    ON CONFLICT DO NOTHING;
    SELECT id, (work_date + start_time + make_interval(mins => slot_minutes * 3)) AT TIME ZONE 'Asia/Ho_Chi_Minh'
    INTO v_shift, v_start
    FROM shift
    WHERE doctor_id = p_staff AND work_date = p_date AND (work_shift_id = p_ws OR start_time = p_ws_start)
    ORDER BY (work_shift_id = p_ws) DESC NULLS LAST
    LIMIT 1;

    INSERT INTO appointment (booking_code, patient_id, booker_phone, visit_date, work_shift_id, specialty_id,
                             shift_id, doctor_id, start_at, is_designated, designation_fee, channel, status,
                             queue_number, checked_in_at, booked_by_user_id, symptoms, created_at)
    VALUES (p_code, p_patient, p_phone, p_date, p_ws, p_specialty,
            v_shift, CASE WHEN v_shift IS NULL THEN NULL ELSE p_staff END, v_start, FALSE, 0, 'WEB', 'DONE',
            CASE WHEN v_shift IS NOT NULL THEN 1 END, COALESCE(v_start, p_date + p_ws_start) - interval '20 minutes',
            p_user, p_symptoms, (p_date - 3) + time '20:00')
    ON CONFLICT DO NOTHING
    RETURNING id INTO v_id;
    RETURN v_id;
END;
$$;

INSERT INTO service (name, type, price)
SELECT v.name, 'LAB', v.price
FROM (VALUES ('Công thức máu', 120000), ('Sinh hóa máu', 180000)) AS v(name, price)
WHERE NOT EXISTS (SELECT 1 FROM service s WHERE s.name = v.name);

INSERT INTO drug (name, active_ingredient, unit, sale_price)
SELECT v.name, v.ingredient, v.unit, v.price
FROM (VALUES ('Amlodipin 5mg', 'Amlodipin', 'Viên nén', 1200),
             ('Amlor 5mg', 'Amlodipin', 'Viên nang', 6500),
             ('Atorvastatin 20mg', 'Atorvastatin', 'Viên nén', 3500),
             ('Metformin 500mg', 'Metformin', 'Viên nén', 900),
             ('Omeprazol 20mg', 'Omeprazol', 'Viên nang', 1500),
             ('Paracetamol 500mg', 'Paracetamol', 'Viên nén', 1000)) AS v(name, ingredient, unit, price)
WHERE NOT EXISTS (SELECT 1 FROM drug d WHERE d.name = v.name);

DO
$$
DECLARE
    c_phone    CONSTANT TEXT := '0396777333';
    c_hash     CONSTANT TEXT := '$2b$10$4akyZvoyUxawSh//7u2Yd./LRDgKBl79/fh7Br9ploxx.bggVEwf2'; -- 12345678
    v_user     BIGINT;
    v_patient  BIGINT;
    v_ws       BIGINT;
    v_ws_start TIME;
    v_ws_end   TIME;
    v_staff    BIGINT[];
    v_room     BIGINT[];
    v_spec     BIGINT[];
    v_slot     INT;
    v_n        INT;
    v_a        BIGINT;
    v_rx       BIGINT;
    v_lab_bio  BIGINT;
    v_lab_cbc  BIGINT;
    i          INT;
BEGIN
    -- 1) Tài khoản + hồ sơ
    SELECT id INTO v_user FROM users WHERE phone = c_phone;
    IF v_user IS NULL THEN
        INSERT INTO users (email, password_hash, full_name, phone, role_id)
        VALUES ('benhnhan.test.0396777333@example.com', c_hash, 'Nguyễn Văn Test', c_phone,
                (SELECT id FROM roles WHERE code = 'PATIENT'))
        RETURNING id INTO v_user;
    ELSE
        UPDATE users SET password_hash = c_hash, enabled = TRUE WHERE id = v_user;
    END IF;

    SELECT id INTO v_patient FROM patient WHERE owner_user_id = v_user AND merged_into_id IS NULL ORDER BY id LIMIT 1;
    IF v_patient IS NULL THEN
        INSERT INTO patient (patient_code, owner_user_id, full_name, phone, source)
        SELECT 'TMP-V32-TEST', u.id, u.full_name, c_phone, 'APP' FROM users u WHERE u.id = v_user
        RETURNING id INTO v_patient;
        UPDATE patient SET patient_code = 'BN' || lpad(id::text, 6, '0') WHERE id = v_patient;
    END IF;
    -- Chỉ điền trường đang trống: không ghi đè thông tin người dùng đã tự nhập
    UPDATE patient
    SET date_of_birth = COALESCE(date_of_birth, DATE '1985-06-15'),
        gender        = COALESCE(gender, 'Nam'),
        address       = COALESCE(address, '12 Nguyễn Trãi, Thanh Xuân, Hà Nội'),
        bhyt_number   = COALESCE(bhyt_number, 'DN4010396777333'),
        bhyt_valid_to = COALESCE(bhyt_valid_to, CURRENT_DATE + 200),
        bhyt_rate     = CASE WHEN bhyt_number IS NULL THEN 80 ELSE bhyt_rate END,
        allergy_note  = COALESCE(allergy_note, 'Dị ứng Penicillin (nổi mề đay)')
    WHERE id = v_patient;

    -- 2) Bác sĩ có phòng, mỗi chuyên khoa một người, tối đa 3 chuyên khoa
    SELECT id, start_time, end_time INTO v_ws, v_ws_start, v_ws_end
    FROM work_shift WHERE active ORDER BY start_time LIMIT 1;
    SELECT array_agg(staff_id ORDER BY spec_id), array_agg(room_id ORDER BY spec_id), array_agg(spec_id ORDER BY spec_id)
    INTO v_staff, v_room, v_spec
    FROM (SELECT DISTINCT ON (s.specialty_id) s.id AS staff_id, r.id AS room_id, s.specialty_id AS spec_id
          FROM staff s
          JOIN users u ON u.id = s.user_id AND u.enabled
          JOIN roles ro ON ro.id = u.role_id AND ro.code = 'DOCTOR'
          JOIN specialty sp ON sp.id = s.specialty_id AND sp.active
          JOIN room r ON r.specialty_id = s.specialty_id AND r.active
          WHERE s.active
          ORDER BY s.specialty_id, s.id, r.id
          LIMIT 3) d;
    IF v_ws IS NULL OR v_staff IS NULL THEN
        RAISE NOTICE 'V32: chưa có buổi khám hoặc bác sĩ có phòng, chỉ tạo tài khoản test';
        RETURN;
    END IF;
    v_n := array_length(v_staff, 1);
    SELECT COALESCE(slot_minutes, 15) INTO v_slot FROM specialty WHERE id = v_spec[1];
    v_slot := COALESCE(v_slot, 15);
    SELECT id INTO v_lab_bio FROM service WHERE name = 'Sinh hóa máu' ORDER BY id LIMIT 1;
    SELECT id INTO v_lab_cbc FROM service WHERE name = 'Công thức máu' ORDER BY id LIMIT 1;

    -- 3) Lượt 1 (−300 ngày, chuyên khoa 1): tăng huyết áp lần đầu, đường huyết + mỡ máu cao; đơn đã phát có thuốc thay thế
    i := 1;
    v_a := pg_temp.mp_appointment('MOCKMP01', v_patient, c_phone, CURRENT_DATE - 300, v_ws, v_ws_start, v_ws_end,
                                  v_staff[i], v_room[i], v_spec[i], v_slot, v_user, 'Đau đầu, chóng mặt buổi sáng');
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, icd10_code, diagnosis, advice,
                                    follow_up_date, signed_at)
        VALUES (v_a, 'Đau đầu, chóng mặt buổi sáng',
                '{"bp": "152/96", "pulse": 88, "temp": 36.8, "spo2": 98, "weight": 74}', 'I10',
                'Tăng huyết áp nguyên phát độ 1', 'Ăn nhạt, giảm mỡ, đi bộ 30 phút mỗi ngày. Đo huyết áp tại nhà.',
                CURRENT_DATE - 270, (CURRENT_DATE - 300) + time '10:30');
        INSERT INTO lab_order (appointment_id, service_id, status, result_text, result_values, result_at)
        VALUES (v_a, v_lab_bio, 'DONE', 'Đường huyết và mỡ máu tăng',
                '[{"code": "Glucose", "value": 7.4, "unit": "mmol/L", "ref_low": 3.9, "ref_high": 6.4},
                  {"code": "HbA1c", "value": 6.9, "unit": "%", "ref_high": 6.4},
                  {"code": "Cholesterol", "value": 6.3, "unit": "mmol/L", "ref_high": 5.2}]',
                (CURRENT_DATE - 300) + time '09:40'),
               (v_a, v_lab_cbc, 'DONE', 'Trong giới hạn bình thường',
                '[{"code": "WBC", "value": 7.1, "unit": "G/L", "ref_low": 4, "ref_high": 10},
                  {"code": "HGB", "value": 148, "unit": "g/L", "ref_low": 130, "ref_high": 170}]',
                (CURRENT_DATE - 300) + time '09:45');
        INSERT INTO prescription (appointment_id, national_rx_code, status, signed_at, dispensed_at)
        VALUES (v_a, 'MOCKMPRX01', 'DISPENSED', (CURRENT_DATE - 300) + time '10:30', (CURRENT_DATE - 300) + time '11:00')
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_rx;
        IF v_rx IS NOT NULL THEN
            INSERT INTO prescription_item (prescription_id, drug_id, quantity, dosage, days, substitute_drug_id,
                                           substitute_status)
            VALUES (v_rx, (SELECT id FROM drug WHERE name = 'Amlodipin 5mg' ORDER BY id LIMIT 1), 30,
                    'Sáng 1 viên sau ăn', 30, (SELECT id FROM drug WHERE name = 'Amlor 5mg' ORDER BY id LIMIT 1),
                    'APPROVED'),
                   (v_rx, (SELECT id FROM drug WHERE name = 'Metformin 500mg' ORDER BY id LIMIT 1), 60,
                    'Sáng 1 viên, tối 1 viên sau ăn', 30, NULL, NULL);
        END IF;
    END IF;

    -- 4) Lượt 2 (−200 ngày, chuyên khoa 2 nếu có): viêm dạ dày, không xét nghiệm, đơn đã ký
    i := LEAST(2, v_n);
    v_a := pg_temp.mp_appointment('MOCKMP02', v_patient, c_phone, CURRENT_DATE - 200, v_ws, v_ws_start, v_ws_end,
                                  v_staff[i], v_room[i], v_spec[i], v_slot, v_user, 'Đau thượng vị, ợ chua');
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, icd10_code, diagnosis, advice, signed_at)
        VALUES (v_a, 'Đau thượng vị, ợ chua sau ăn',
                '{"bp": "140/90", "pulse": 82, "temp": 36.6, "spo2": 98, "weight": 72.5}', 'K29.7',
                'Viêm dạ dày', 'Ăn đúng giờ, tránh đồ cay, rượu bia.', (CURRENT_DATE - 200) + time '09:15');
        v_rx := NULL;
        INSERT INTO prescription (appointment_id, national_rx_code, status, signed_at)
        VALUES (v_a, 'MOCKMPRX02', 'SIGNED', (CURRENT_DATE - 200) + time '09:15')
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_rx;
        IF v_rx IS NOT NULL THEN
            INSERT INTO prescription_item (prescription_id, drug_id, quantity, dosage, days)
            VALUES (v_rx, (SELECT id FROM drug WHERE name = 'Omeprazol 20mg' ORDER BY id LIMIT 1), 28,
                    'Sáng 1 viên, tối 1 viên trước ăn 30 phút', 14);
        END IF;
    END IF;

    -- 5) Lượt 3 (−120 ngày, chuyên khoa 1): tái khám, chỉ số giảm nhưng còn cao, thêm thuốc mỡ máu
    i := 1;
    v_a := pg_temp.mp_appointment('MOCKMP03', v_patient, c_phone, CURRENT_DATE - 120, v_ws, v_ws_start, v_ws_end,
                                  v_staff[i], v_room[i], v_spec[i], v_slot, v_user, 'Tái khám huyết áp');
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, icd10_code, diagnosis, advice,
                                    follow_up_date, signed_at)
        VALUES (v_a, 'Tái khám huyết áp, thỉnh thoảng còn đau đầu',
                '{"bp": "136/86", "pulse": 80, "temp": 36.7, "spo2": 98, "weight": 71}', 'E78.5',
                'Tăng huyết áp độ 1 kèm rối loạn lipid máu', 'Duy trì chế độ ăn, thêm thuốc mỡ máu.',
                CURRENT_DATE - 30, (CURRENT_DATE - 120) + time '10:00');
        INSERT INTO lab_order (appointment_id, service_id, status, result_text, result_values, result_at)
        VALUES (v_a, v_lab_bio, 'DONE', 'Đường huyết, HbA1c, Cholesterol giảm nhưng còn cao',
                '[{"code": "Glucose", "value": 6.7, "unit": "mmol/L", "ref_low": 3.9, "ref_high": 6.4},
                  {"code": "HbA1c", "value": 6.5, "unit": "%", "ref_high": 6.4},
                  {"code": "Cholesterol", "value": 5.6, "unit": "mmol/L", "ref_high": 5.2}]',
                (CURRENT_DATE - 120) + time '09:30');
        v_rx := NULL;
        INSERT INTO prescription (appointment_id, national_rx_code, status, signed_at, dispensed_at)
        VALUES (v_a, 'MOCKMPRX03', 'DISPENSED', (CURRENT_DATE - 120) + time '10:00', (CURRENT_DATE - 120) + time '10:40')
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_rx;
        IF v_rx IS NOT NULL THEN
            INSERT INTO prescription_item (prescription_id, drug_id, quantity, dosage, days)
            VALUES (v_rx, (SELECT id FROM drug WHERE name = 'Amlodipin 5mg' ORDER BY id LIMIT 1), 30,
                    'Sáng 1 viên sau ăn', 30),
                   (v_rx, (SELECT id FROM drug WHERE name = 'Atorvastatin 20mg' ORDER BY id LIMIT 1), 30,
                    'Tối 1 viên', 30),
                   (v_rx, (SELECT id FROM drug WHERE name = 'Metformin 500mg' ORDER BY id LIMIT 1), 60,
                    'Sáng 1 viên, tối 1 viên sau ăn', 30);
        END IF;
    END IF;

    -- 6) Lượt 4 (−60 ngày, chuyên khoa 3 nếu có): viêm họng cấp, sốt, không xét nghiệm
    i := LEAST(3, v_n);
    v_a := pg_temp.mp_appointment('MOCKMP04', v_patient, c_phone, CURRENT_DATE - 60, v_ws, v_ws_start, v_ws_end,
                                  v_staff[i], v_room[i], v_spec[i], v_slot, v_user, 'Sốt, đau họng');
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, icd10_code, diagnosis, advice, signed_at)
        VALUES (v_a, 'Sốt 38°C, đau họng, nuốt vướng',
                '{"bp": "130/84", "pulse": 96, "temp": 38.3, "spo2": 97, "weight": 70.5}', 'J02.9',
                'Viêm họng cấp', 'Súc miệng nước muối. Không dùng nhóm Penicillin (dị ứng).',
                (CURRENT_DATE - 60) + time '08:50');
        v_rx := NULL;
        INSERT INTO prescription (appointment_id, national_rx_code, status, signed_at)
        VALUES (v_a, 'MOCKMPRX04', 'SIGNED', (CURRENT_DATE - 60) + time '08:50')
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_rx;
        IF v_rx IS NOT NULL THEN
            INSERT INTO prescription_item (prescription_id, drug_id, quantity, dosage, days)
            VALUES (v_rx, (SELECT id FROM drug WHERE name = 'Paracetamol 500mg' ORDER BY id LIMIT 1), 10,
                    'Uống 1 viên khi sốt trên 38.5°C, cách nhau ít nhất 4 giờ', 5);
        END IF;
    END IF;

    -- 7) Lượt 5 (−20 ngày, chuyên khoa 1): chỉ số về bình thường, hẹn tái khám tương lai
    i := 1;
    v_a := pg_temp.mp_appointment('MOCKMP05', v_patient, c_phone, CURRENT_DATE - 20, v_ws, v_ws_start, v_ws_end,
                                  v_staff[i], v_room[i], v_spec[i], v_slot, v_user, 'Tái khám định kỳ');
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, icd10_code, diagnosis, advice,
                                    follow_up_date, signed_at)
        VALUES (v_a, 'Tái khám định kỳ, không đau đầu',
                '{"bp": "124/80", "pulse": 74, "temp": 36.5, "spo2": 99, "weight": 69}', 'I10',
                'Tăng huyết áp độ 1 — đã kiểm soát', 'Tiếp tục thuốc, tái khám sau 3 tháng.',
                CURRENT_DATE + 70, (CURRENT_DATE - 20) + time '09:20');
        INSERT INTO lab_order (appointment_id, service_id, status, result_text, result_values, result_at)
        VALUES (v_a, v_lab_bio, 'DONE', 'Các chỉ số trong giới hạn',
                '[{"code": "Glucose", "value": 5.8, "unit": "mmol/L", "ref_low": 3.9, "ref_high": 6.4},
                  {"code": "HbA1c", "value": 6.1, "unit": "%", "ref_high": 6.4},
                  {"code": "Cholesterol", "value": 4.8, "unit": "mmol/L", "ref_high": 5.2}]',
                (CURRENT_DATE - 20) + time '08:50');
        v_rx := NULL;
        INSERT INTO prescription (appointment_id, national_rx_code, status, signed_at)
        VALUES (v_a, 'MOCKMPRX05', 'SIGNED', (CURRENT_DATE - 20) + time '09:20')
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_rx;
        IF v_rx IS NOT NULL THEN
            INSERT INTO prescription_item (prescription_id, drug_id, quantity, dosage, days)
            VALUES (v_rx, (SELECT id FROM drug WHERE name = 'Amlodipin 5mg' ORDER BY id LIMIT 1), 90,
                    'Sáng 1 viên sau ăn', 90),
                   (v_rx, (SELECT id FROM drug WHERE name = 'Atorvastatin 20mg' ORDER BY id LIMIT 1), 90,
                    'Tối 1 viên', 90);
        END IF;
    END IF;

    -- 8) Lượt 6 (−5 ngày): đã khám nhưng bệnh án chưa ký → không hiện ở Lịch sử khám / tổng hợp (AC-21)
    v_a := pg_temp.mp_appointment('MOCKMP06', v_patient, c_phone, CURRENT_DATE - 5, v_ws, v_ws_start, v_ws_end,
                                  v_staff[1], v_room[1], v_spec[1], v_slot, v_user, 'Ho khan');
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, vital_signs, diagnosis)
        VALUES (v_a, 'Ho khan', '{"bp": "180/110"}', 'Đang chờ kết quả');
    END IF;
END;
$$;

DROP FUNCTION pg_temp.mp_appointment(TEXT, BIGINT, TEXT, DATE, BIGINT, TIME, TIME, BIGINT, BIGINT, BIGINT, INT, BIGINT,
                                     TEXT);
