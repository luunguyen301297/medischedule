-- Lịch hẹn mẫu cho tài khoản bệnh nhân test chính SĐT 0396777333 (tạo ở V32): đủ các trạng thái để kiểm "Lịch hẹn của
-- tôi", quầy lễ tân, hàng chờ. Bổ sung theo yêu cầu user trong task patient-medical-profile (GĐ-09 của V32 áp dụng:
-- tài khoản test, xoá/khoá trước khi lên production).
--
-- - Hôm nay: ĐÃ CHECK-IN, có số thứ tự (số kế tiếp trong ca, không đụng số của bệnh nhân thật).
-- - Sắp tới: +3 ngày có bác sĩ (chỉ định), +10 ngày chưa xếp bác sĩ, ngày tái khám của lượt MOCKMP05 (V32) — để trang
--   hồ sơ lượt khám hiện "đã đặt lịch tái khám".
-- - Đã qua: −40 ngày ĐÃ HỦY (lý do + thời điểm hủy), −90 ngày VẮNG MẶT.
-- - Ngày tính theo CURRENT_DATE lúc chạy: sau vài ngày lịch "hôm nay" thành lịch quá khứ vẫn CHECKED_IN — chấp nhận
--   (dữ liệu mẫu). Giờ khám chọn khung trống đầu tiên của ca (uq_appointment_doctor_slot).
-- - Chạy lại không trùng: booking_code cố định MOCKMP11…16. Không có tài khoản / buổi khám / bác sĩ có phòng → bỏ qua.

CREATE FUNCTION pg_temp.mp_booking(p_code TEXT, p_patient BIGINT, p_phone TEXT, p_date DATE, p_ws BIGINT,
                                   p_ws_start TIME, p_ws_end TIME, p_staff BIGINT, p_room BIGINT, p_specialty BIGINT,
                                   p_slot INT, p_user BIGINT, p_status TEXT, p_symptoms TEXT)
    RETURNS BIGINT LANGUAGE plpgsql AS
$$
DECLARE
    v_shift BIGINT;
    v_start TIMESTAMPTZ;
    v_queue SMALLINT;
    v_id    BIGINT;
BEGIN
    IF p_staff IS NOT NULL THEN
        INSERT INTO shift (doctor_id, room_id, work_date, start_time, end_time, slot_minutes, max_patients,
                           work_shift_id)
        VALUES (p_staff, p_room, p_date, p_ws_start, p_ws_end, p_slot, 18, p_ws)
        ON CONFLICT DO NOTHING;
        SELECT id INTO v_shift
        FROM shift
        WHERE doctor_id = p_staff AND work_date = p_date AND (work_shift_id = p_ws OR start_time = p_ws_start)
        ORDER BY (work_shift_id = p_ws) DESC NULLS LAST
        LIMIT 1;
        -- Khung giờ trống đầu tiên của ca
        SELECT (s.work_date + s.start_time + make_interval(mins => s.slot_minutes * k)) AT TIME ZONE 'Asia/Ho_Chi_Minh'
        INTO v_start
        FROM shift s, generate_series(0, 40) k
        WHERE s.id = v_shift
          AND s.start_time + make_interval(mins => s.slot_minutes * k) < s.end_time
          AND NOT EXISTS (SELECT 1 FROM appointment a
                          WHERE a.doctor_id = p_staff
                            AND a.start_at = (s.work_date + s.start_time + make_interval(mins => s.slot_minutes * k))
                                AT TIME ZONE 'Asia/Ho_Chi_Minh')
        ORDER BY k
        LIMIT 1;
        IF v_start IS NULL THEN
            v_shift := NULL; -- ca đã kín: để lịch chưa xếp bác sĩ
        END IF;
    END IF;
    IF p_status = 'CHECKED_IN' AND v_shift IS NOT NULL THEN
        SELECT COALESCE(max(queue_number), 0) + 1 INTO v_queue FROM appointment WHERE shift_id = v_shift;
    END IF;

    INSERT INTO appointment (booking_code, patient_id, booker_phone, visit_date, work_shift_id, specialty_id,
                             shift_id, doctor_id, start_at, is_designated, designation_fee, channel, status,
                             queue_number, checked_in_at, booked_by_user_id, symptoms, created_at)
    VALUES (p_code, p_patient, p_phone, p_date, p_ws, p_specialty,
            v_shift, CASE WHEN v_shift IS NULL THEN NULL ELSE p_staff END, v_start,
            v_shift IS NOT NULL, CASE WHEN v_shift IS NOT NULL THEN 100000 ELSE 0 END, 'WEB', p_status, v_queue,
            CASE WHEN p_status = 'CHECKED_IN' THEN LEAST(now(), COALESCE(v_start, p_date + p_ws_start) - interval '15 minutes') END,
            p_user, p_symptoms, LEAST((p_date - 2) + time '20:00', now() - interval '1 hour'))
    ON CONFLICT DO NOTHING
    RETURNING id INTO v_id;
    RETURN v_id;
END;
$$;

DO
$$
DECLARE
    c_phone    CONSTANT TEXT := '0396777333';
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
    v_follow   DATE;
    v_a        BIGINT;
BEGIN
    SELECT id INTO v_user FROM users WHERE phone = c_phone;
    SELECT id INTO v_patient FROM patient WHERE owner_user_id = v_user AND merged_into_id IS NULL ORDER BY id LIMIT 1;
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
    IF v_patient IS NULL OR v_ws IS NULL OR v_staff IS NULL THEN
        RAISE NOTICE 'V35: chưa có tài khoản test / buổi khám / bác sĩ có phòng, bỏ qua lịch mẫu';
        RETURN;
    END IF;
    v_n := array_length(v_staff, 1);
    SELECT COALESCE(slot_minutes, 15) INTO v_slot FROM specialty WHERE id = v_spec[1];
    v_slot := COALESCE(v_slot, 15);

    -- Hôm nay, đã check-in, đang chờ khám
    v_a := pg_temp.mp_booking('MOCKMP11', v_patient, c_phone, CURRENT_DATE, v_ws, v_ws_start, v_ws_end,
                              v_staff[1], v_room[1], v_spec[1], v_slot, v_user, 'CHECKED_IN',
                              'Tái khám huyết áp, thỉnh thoảng chóng mặt');
    -- +3 ngày, có bác sĩ chỉ định
    v_a := pg_temp.mp_booking('MOCKMP12', v_patient, c_phone, CURRENT_DATE + 3, v_ws, v_ws_start, v_ws_end,
                              v_staff[LEAST(2, v_n)], v_room[LEAST(2, v_n)], v_spec[LEAST(2, v_n)], v_slot, v_user,
                              'BOOKED', 'Đau thượng vị trở lại sau ăn');
    -- +10 ngày, chưa xếp bác sĩ
    v_a := pg_temp.mp_booking('MOCKMP13', v_patient, c_phone, CURRENT_DATE + 10, v_ws, v_ws_start, v_ws_end,
                              NULL, NULL, v_spec[LEAST(3, v_n)], v_slot, v_user, 'BOOKED', 'Ngứa, nổi mẩn đỏ ở tay');
    -- Lịch tái khám theo hẹn của lượt MOCKMP05 (V32)
    SELECT mr.follow_up_date INTO v_follow
    FROM medical_record mr JOIN appointment a ON a.id = mr.appointment_id
    WHERE a.booking_code = 'MOCKMP05';
    IF v_follow IS NOT NULL AND v_follow > CURRENT_DATE THEN
        v_a := pg_temp.mp_booking('MOCKMP14', v_patient, c_phone, v_follow, v_ws, v_ws_start, v_ws_end,
                                  v_staff[1], v_room[1], v_spec[1], v_slot, v_user, 'BOOKED', 'Tái khám định kỳ theo hẹn');
    END IF;
    -- −40 ngày, đã hủy
    v_a := pg_temp.mp_booking('MOCKMP15', v_patient, c_phone, CURRENT_DATE - 40, v_ws, v_ws_start, v_ws_end,
                              NULL, NULL, v_spec[1], v_slot, v_user, 'CANCELLED', 'Khám tổng quát');
    IF v_a IS NOT NULL THEN
        UPDATE appointment SET cancel_reason = 'Bận công tác đột xuất', cancelled_at = (CURRENT_DATE - 42) + time '19:30'
        WHERE id = v_a;
    END IF;
    -- −90 ngày, vắng mặt
    v_a := pg_temp.mp_booking('MOCKMP16', v_patient, c_phone, CURRENT_DATE - 90, v_ws, v_ws_start, v_ws_end,
                              NULL, NULL, v_spec[LEAST(2, v_n)], v_slot, v_user, 'NO_SHOW', 'Đau đầu');
END;
$$;

DROP FUNCTION pg_temp.mp_booking(TEXT, BIGINT, TEXT, DATE, BIGINT, TIME, TIME, BIGINT, BIGINT, BIGINT, INT, BIGINT, TEXT,
                                 TEXT);
