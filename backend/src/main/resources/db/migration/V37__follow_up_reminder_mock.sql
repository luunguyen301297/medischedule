-- Dữ liệu mẫu cho trang "Nhắc tái khám" (/admin/follow-ups) và chuông thông báo khu bệnh nhân.
-- Thiết kế: docs/design/follow-up-reminder-tech-design.md §2, TL Action Item 4.
--
-- Lưu ý:
-- - Chạy ở MỌI môi trường. Chỉ tạo tài khoản vai trò PATIENT, email miền example.com; mật khẩu như V24 (bcrypt của chuỗi
--   ngẫu nhiên không lưu ở đâu → không đăng nhập được). Dev/QA muốn đăng nhập thì đặt lại password_hash trên DB đó.
-- - Ngày tính theo CURRENT_DATE lúc chạy migration: tái khám hôm nay, +3, +6 ngày, quá hạn 5 ngày.
-- - Từ V26 mỗi tài khoản tối đa một hồ sơ (không còn hồ sơ người thân) nên không có ca "hồ sơ người thân".
-- - Kịch bản:
--   FU1 có tài khoản, tái khám hôm nay            → hiện
--   FU2 có tài khoản, tái khám +3 ngày             → hiện
--   FU3 KHÔNG tài khoản, tái khám +6 ngày          → hiện, ô chọn bị khoá
--   FU4 có tài khoản, quá hạn 5 ngày               → hiện khi chọn "Quá hạn"
--   FU5 có tài khoản, hẹn +2 nhưng đã đặt lịch sau → ẩn (AC-09)
--   FU6 có tài khoản, bệnh án cũ có hẹn +4 nhưng bệnh án mới nhất không hẹn → ẩn (AC-08)
-- - Chạy lại không trùng: booking_code cố định MOCKFU01…08 (UNIQUE), tài khoản/hồ sơ tìm theo email/SĐT trước khi tạo.
--   Chưa có buổi khám (work_shift) → bỏ qua.

CREATE OR REPLACE FUNCTION pg_temp.fu_appointment(p_code TEXT, p_patient BIGINT, p_phone TEXT, p_date DATE, p_ws BIGINT,
                                       p_ws_start TIME, p_ws_end TIME, p_staff BIGINT, p_room BIGINT,
                                       p_specialty BIGINT, p_slot INT, p_status TEXT, p_user BIGINT)
    RETURNS BIGINT LANGUAGE plpgsql AS
$$
DECLARE
    v_shift BIGINT;
    v_start TIMESTAMPTZ;
    v_id    BIGINT;
BEGIN
    IF p_staff IS NOT NULL AND p_room IS NOT NULL AND p_status <> 'BOOKED' THEN
        INSERT INTO shift (doctor_id, room_id, work_date, start_time, end_time, slot_minutes, max_patients,
                           work_shift_id)
        VALUES (p_staff, p_room, p_date, p_ws_start, p_ws_end, p_slot, 18, p_ws)
        ON CONFLICT DO NOTHING;
        SELECT id, (work_date + start_time + make_interval(mins => slot_minutes * 5)) AT TIME ZONE 'Asia/Ho_Chi_Minh'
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
            v_shift, CASE WHEN v_shift IS NULL THEN NULL ELSE p_staff END, v_start, FALSE, 0, 'WEB', p_status,
            CASE WHEN p_status = 'DONE' AND v_shift IS NOT NULL THEN 1 END,
            CASE WHEN p_status = 'DONE' THEN COALESCE(v_start, p_date + p_ws_start) - interval '20 minutes' END,
            p_user, 'Khám định kỳ', LEAST((p_date - 3) + time '20:00', now() - interval '1 hour'))
    ON CONFLICT DO NOTHING
    RETURNING id INTO v_id;
    RETURN v_id;
END;
$$;

-- Tài khoản (nếu p_email khác NULL) + hồ sơ bệnh nhân, tìm theo SĐT hồ sơ trước khi tạo.
CREATE OR REPLACE FUNCTION pg_temp.fu_patient(p_email TEXT, p_phone TEXT, p_name TEXT, p_dob DATE, p_gender TEXT)
    RETURNS BIGINT LANGUAGE plpgsql AS
$$
DECLARE
    v_user    BIGINT;
    v_patient BIGINT;
BEGIN
    IF p_email IS NOT NULL THEN
        SELECT id INTO v_user FROM users WHERE email = p_email;
        IF v_user IS NULL THEN
            INSERT INTO users (email, password_hash, full_name, phone, role_id)
            VALUES (p_email, '$2b$10$rpxBBDJh6GlGn2lhMWZmyOYTNoSrmuipH.5PUhtEnRJOo8y7tYfga', p_name, p_phone,
                    (SELECT id FROM roles WHERE code = 'PATIENT'))
            ON CONFLICT DO NOTHING
            RETURNING id INTO v_user;
        END IF;
        SELECT id INTO v_patient FROM patient WHERE owner_user_id = v_user;
    END IF;
    IF v_patient IS NULL THEN
        SELECT id INTO v_patient FROM patient
        WHERE phone = p_phone AND full_name = p_name AND merged_into_id IS NULL ORDER BY id LIMIT 1;
    END IF;
    IF v_patient IS NULL THEN
        INSERT INTO patient (patient_code, owner_user_id, full_name, date_of_birth, gender, phone, source)
        VALUES ('TMP-V34-' || p_phone, v_user, p_name, p_dob, p_gender, p_phone,
                CASE WHEN v_user IS NULL THEN 'RECEPTION' ELSE 'APP' END)
        RETURNING id INTO v_patient;
        UPDATE patient SET patient_code = 'BN' || lpad(id::text, 6, '0') WHERE id = v_patient;
    END IF;
    RETURN v_patient;
END;
$$;

DO
$$
DECLARE
    v_ws       BIGINT;
    v_ws_start TIME;
    v_ws_end   TIME;
    v_staff    BIGINT;
    v_room     BIGINT;
    v_spec     BIGINT;
    v_slot     INT;
    v_p        BIGINT;
    v_a        BIGINT;
BEGIN
    SELECT id, start_time, end_time INTO v_ws, v_ws_start, v_ws_end
    FROM work_shift WHERE active ORDER BY start_time LIMIT 1;
    IF v_ws IS NULL THEN
        RAISE NOTICE 'V37: chưa có buổi khám nào, bỏ qua dữ liệu mẫu nhắc tái khám';
        RETURN;
    END IF;

    -- Bác sĩ có phòng (DB dev đã seed); không có thì lượt khám không gắn bác sĩ (cột bác sĩ để trống)
    SELECT s.id, r.id, s.specialty_id INTO v_staff, v_room, v_spec
    FROM staff s
    JOIN users u ON u.id = s.user_id AND u.enabled
    JOIN roles ro ON ro.id = u.role_id AND ro.code = 'DOCTOR'
    JOIN specialty sp ON sp.id = s.specialty_id AND sp.active
    JOIN room r ON r.specialty_id = s.specialty_id AND r.active
    WHERE s.active
    ORDER BY s.id, r.id
    LIMIT 1;
    IF v_spec IS NULL THEN
        SELECT id INTO v_spec FROM specialty WHERE active ORDER BY id LIMIT 1;
    END IF;
    SELECT slot_minutes INTO v_slot FROM specialty WHERE id = v_spec;
    v_slot := COALESCE(v_slot, 15);

    -- FU1: hôm nay
    v_p := pg_temp.fu_patient('taikham.mau1@example.com', '0999034001', 'Trần Thị Tái Khám', DATE '1978-03-12', 'Nữ');
    v_a := pg_temp.fu_appointment('MOCKFU01', v_p, '0999034001', CURRENT_DATE - 30, v_ws, v_ws_start, v_ws_end,
                                  v_staff, v_room, v_spec, v_slot, 'DONE',
                                  (SELECT owner_user_id FROM patient WHERE id = v_p));
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, icd10_code, diagnosis, advice, follow_up_date, signed_at)
        VALUES (v_a, 'Đau đầu, hoa mắt', 'I10', 'Tăng huyết áp nguyên phát',
                'Ăn nhạt, đo huyết áp sáng tối, uống thuốc đều. Tái khám sau 1 tháng mang theo sổ theo dõi huyết áp.',
                CURRENT_DATE, (CURRENT_DATE - 30) + time '10:00');
    END IF;

    -- FU2: +3 ngày
    v_p := pg_temp.fu_patient('taikham.mau2@example.com', '0999034002', 'Lê Văn Hẹn', DATE '1965-11-02', 'Nam');
    v_a := pg_temp.fu_appointment('MOCKFU02', v_p, '0999034002', CURRENT_DATE - 14, v_ws, v_ws_start, v_ws_end,
                                  v_staff, v_room, v_spec, v_slot, 'DONE',
                                  (SELECT owner_user_id FROM patient WHERE id = v_p));
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, icd10_code, diagnosis, advice, follow_up_date, signed_at)
        VALUES (v_a, 'Khát nhiều, tiểu nhiều', 'E11', 'Đái tháo đường type 2',
                'Hạn chế tinh bột, đi bộ 30 phút mỗi ngày. Nhịn ăn sáng khi tái khám để xét nghiệm đường huyết.',
                CURRENT_DATE + 3, (CURRENT_DATE - 14) + time '09:30');
    END IF;

    -- FU3: không tài khoản, +6 ngày
    v_p := pg_temp.fu_patient(NULL, '0999034003', 'Phạm Thị Không Tài Khoản', DATE '1990-07-20', 'Nữ');
    v_a := pg_temp.fu_appointment('MOCKFU03', v_p, '0999034003', CURRENT_DATE - 7, v_ws, v_ws_start, v_ws_end,
                                  v_staff, v_room, v_spec, v_slot, 'DONE', NULL);
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, icd10_code, diagnosis, advice, follow_up_date, signed_at)
        VALUES (v_a, 'Ho, sốt nhẹ', 'J20.9', 'Viêm phế quản cấp', 'Uống nhiều nước, nghỉ ngơi.',
                CURRENT_DATE + 6, (CURRENT_DATE - 7) + time '15:00');
    END IF;

    -- FU4: quá hạn 5 ngày
    v_p := pg_temp.fu_patient('taikham.mau4@example.com', '0999034004', 'Nguyễn Văn Quá Hạn', DATE '1955-01-30', 'Nam');
    v_a := pg_temp.fu_appointment('MOCKFU04', v_p, '0999034004', CURRENT_DATE - 35, v_ws, v_ws_start, v_ws_end,
                                  v_staff, v_room, v_spec, v_slot, 'DONE',
                                  (SELECT owner_user_id FROM patient WHERE id = v_p));
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, icd10_code, diagnosis, advice, follow_up_date, signed_at)
        VALUES (v_a, 'Đau khớp gối', 'M17', 'Thoái hoá khớp gối', 'Giảm cân, tập vật lý trị liệu.',
                CURRENT_DATE - 5, (CURRENT_DATE - 35) + time '08:45');
    END IF;

    -- FU5: hẹn +2 nhưng đã đặt lịch sau buổi khám → ẩn
    v_p := pg_temp.fu_patient('taikham.mau5@example.com', '0999034005', 'Hoàng Thị Đã Đặt', DATE '1982-09-09', 'Nữ');
    v_a := pg_temp.fu_appointment('MOCKFU05', v_p, '0999034005', CURRENT_DATE - 20, v_ws, v_ws_start, v_ws_end,
                                  v_staff, v_room, v_spec, v_slot, 'DONE',
                                  (SELECT owner_user_id FROM patient WHERE id = v_p));
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, icd10_code, diagnosis, advice, follow_up_date, signed_at)
        VALUES (v_a, 'Đau thượng vị', 'K29.7', 'Viêm dạ dày', 'Ăn đúng giờ, tránh đồ cay.',
                CURRENT_DATE + 2, (CURRENT_DATE - 20) + time '09:00');
    END IF;
    PERFORM pg_temp.fu_appointment('MOCKFU06', v_p, '0999034005', CURRENT_DATE + 2, v_ws, v_ws_start, v_ws_end,
                                   NULL, NULL, v_spec, v_slot, 'BOOKED',
                                   (SELECT owner_user_id FROM patient WHERE id = v_p));

    -- FU6: bệnh án cũ hẹn +4, bệnh án mới nhất không hẹn → ẩn
    v_p := pg_temp.fu_patient('taikham.mau6@example.com', '0999034006', 'Vũ Văn Đã Khỏi', DATE '2000-04-18', 'Nam');
    v_a := pg_temp.fu_appointment('MOCKFU07', v_p, '0999034006', CURRENT_DATE - 40, v_ws, v_ws_start, v_ws_end,
                                  v_staff, v_room, v_spec, v_slot, 'DONE',
                                  (SELECT owner_user_id FROM patient WHERE id = v_p));
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, icd10_code, diagnosis, advice, follow_up_date, signed_at)
        VALUES (v_a, 'Ngứa, nổi mẩn', 'L50', 'Mày đay', 'Tránh dị nguyên.',
                CURRENT_DATE + 4, (CURRENT_DATE - 40) + time '14:00');
    END IF;
    v_a := pg_temp.fu_appointment('MOCKFU08', v_p, '0999034006', CURRENT_DATE - 10, v_ws, v_ws_start, v_ws_end,
                                  v_staff, v_room, v_spec, v_slot, 'DONE',
                                  (SELECT owner_user_id FROM patient WHERE id = v_p));
    IF v_a IS NOT NULL THEN
        INSERT INTO medical_record (appointment_id, symptoms, icd10_code, diagnosis, advice, signed_at)
        VALUES (v_a, 'Hết ngứa', 'L50', 'Mày đay đã ổn định', 'Không cần tái khám.',
                (CURRENT_DATE - 10) + time '14:00');
    END IF;
END;
$$;
