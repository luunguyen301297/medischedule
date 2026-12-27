# ============================================================================
# Script tự động sinh mới dữ liệu QA cho Mobile App (Lô 1 & Lô 2)
# Mỗi lần chạy sẽ xóa sạch bộ dữ liệu QA cũ (benhnhan.qa / benhnhan.moi / mã QA*)
# và sinh mới lại theo ngày hôm nay (Asia/Ho_Chi_Minh) + mã lịch mới.
# ============================================================================
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)

$root = Split-Path $PSScriptRoot -Parent
$envFile = Join-Path $root '.env'
if (Test-Path $envFile) {
    Get-Content $envFile -Encoding UTF8 | Where-Object { $_ -match '^\s*[A-Za-z_][A-Za-z0-9_]*=' } | ForEach-Object {
        $k, $v = $_ -split '=', 2
        if (-not [Environment]::GetEnvironmentVariable($k.Trim())) {
            Set-Item -Path "env:$($k.Trim())" -Value $v.Trim()
        }
    }
}

$flywayLoc = $env:FLYWAY_LOCATIONS
if ($flywayLoc -and ($flywayLoc -notmatch 'db/seed')) {
    Write-Output "QA_SEED_SKIPPED: FLYWAY_LOCATIONS does not include db/seed."
    exit 0
}

$dockerExe = (Get-Command docker -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -First 1)
if (-not $dockerExe) {
    $fallbackDocker = 'D:\Docker\App\resources\bin\docker.exe'
    if (Test-Path $fallbackDocker) { $dockerExe = $fallbackDocker }
}
if (-not $dockerExe) {
    Write-Warning "Khong tim thay Docker CLI, bo qua sinh QA seed."
    exit 0
}

$pgUser = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { 'medischedule' }
$pgDb = if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { 'medischedule' }

# Sinh hậu tố ngẫu nhiên 4 ký tự cho mỗi lần chạy để mã đặt lịch luôn mới
$chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'
$rng = [System.Random]::new()
$tag = -join (1..4 | ForEach-Object { $chars[$rng.Next(0, $chars.Length)] })

$sql = @"
\set ON_ERROR_STOP on
SET client_encoding = 'UTF8';
CREATE EXTENSION IF NOT EXISTS pgcrypto;

DO `$`$
DECLARE
    v_today DATE := (NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE;
    v_role_patient SMALLINT;
    v_user_qa BIGINT;
    v_user_new BIGINT;
    v_patient_qa BIGINT;
    v_doc1_id BIGINT;
    v_doc1_spec BIGINT;
    v_doc1_room BIGINT;
    v_doc2_id BIGINT;
    v_doc2_spec BIGINT;
    v_doc2_room BIGINT;
    v_ws_morning BIGINT;
    v_ws_afternoon BIGINT;
    v_shift_today BIGINT;
    v_shift_d2 BIGINT;
    v_shift_past BIGINT;
    v_appt_today BIGINT;
    v_appt_future BIGINT;
    v_appt_family BIGINT;
    v_d INT;
    v_code_prefix TEXT := 'QA$tag';
BEGIN
    SELECT id INTO v_role_patient FROM roles WHERE code = 'PATIENT';
    IF v_role_patient IS NULL THEN
        RAISE EXCEPTION 'Thieu role PATIENT trong bang roles';
    END IF;

    -- 1. Dọn sạch bộ dữ liệu QA cũ của lần chạy trước
    DELETE FROM notification
    WHERE dedupe_key LIKE 'qa_mobile_%'
       OR user_id IN (SELECT id FROM users WHERE email IN ('benhnhan.qa@medischedule.local', 'benhnhan.moi@medischedule.local'))
       OR created_by_user_id IN (SELECT id FROM users WHERE email IN ('benhnhan.qa@medischedule.local', 'benhnhan.moi@medischedule.local'));

    DELETE FROM doctor_request
    WHERE phone IN ('0901234500', '0901234501');

    DELETE FROM appointment
    WHERE booking_code LIKE 'QA%'
       OR booker_phone IN ('0901234500', '0901234501')
       OR booked_by_user_id IN (SELECT id FROM users WHERE email IN ('benhnhan.qa@medischedule.local', 'benhnhan.moi@medischedule.local'));

    DELETE FROM patient
    WHERE patient_code IN ('BNQA001')
       OR phone IN ('0901234500', '0901234501')
       OR owner_user_id IN (SELECT id FROM users WHERE email IN ('benhnhan.qa@medischedule.local', 'benhnhan.moi@medischedule.local'));

    DELETE FROM users
    WHERE email IN ('benhnhan.qa@medischedule.local', 'benhnhan.moi@medischedule.local');

    -- 2. Tạo mới 2 tài khoản test (mật khẩu: demo@123)
    INSERT INTO users (email, username, password_hash, full_name, phone, role_id, enabled)
    VALUES (
        'benhnhan.qa@medischedule.local',
        'benhnhan_qa',
        crypt('demo@123', gen_salt('bf', 10)),
        'Nguyễn Minh Anh (QA)',
        '0901234500',
        v_role_patient,
        TRUE
    )
    RETURNING id INTO v_user_qa;

    INSERT INTO users (email, username, password_hash, full_name, phone, role_id, enabled)
    VALUES (
        'benhnhan.moi@medischedule.local',
        'benhnhan_moi',
        crypt('demo@123', gen_salt('bf', 10)),
        'Trần Bảo Châu (Mới)',
        '0901234501',
        v_role_patient,
        TRUE
    )
    RETURNING id INTO v_user_new;

    -- 3. Tạo hồ sơ bệnh nhân cho benhnhan.qa (thẻ BHYT chờ quầy xác nhận: bhyt_rate = NULL)
    --    Tài khoản benhnhan.moi cố tình KHÔNG tạo hồ sơ để test 204 No Content
    INSERT INTO patient (
        patient_code, owner_user_id, full_name, date_of_birth, gender,
        national_id, phone, address, bhyt_number, bhyt_valid_to, bhyt_rate,
        allergy_note, source
    ) VALUES (
        'BNQA001', v_user_qa, 'Nguyễn Minh Anh (QA)', DATE '1995-08-20', 'Nữ',
        '079095009988', '0901234500', '125 Nguyễn Văn Linh, Q.7, TP.HCM',
        'DN4797909012345', DATE '2028-12-31', NULL,
        'Dị ứng Penicillin', 'APP'
    )
    RETURNING id INTO v_patient_qa;

    -- 4. Lấy 2 bác sĩ & phòng khám đang hoạt động + buổi Sáng/Chiều
    SELECT id INTO v_ws_morning FROM work_shift ORDER BY id LIMIT 1;
    SELECT id INTO v_ws_afternoon FROM work_shift ORDER BY id OFFSET 1 LIMIT 1;
    IF v_ws_afternoon IS NULL THEN v_ws_afternoon := v_ws_morning; END IF;

    SELECT st.id, st.specialty_id, r.id
    INTO v_doc1_id, v_doc1_spec, v_doc1_room
    FROM staff st
    JOIN room r ON r.specialty_id = st.specialty_id
    WHERE st.active AND st.accepts_designation
    ORDER BY st.id LIMIT 1;

    SELECT st.id, st.specialty_id, r.id
    INTO v_doc2_id, v_doc2_spec, v_doc2_room
    FROM staff st
    JOIN room r ON r.specialty_id = st.specialty_id
    WHERE st.active AND st.accepts_designation AND st.id <> v_doc1_id
    ORDER BY st.id LIMIT 1;

    IF v_doc2_id IS NULL THEN
        v_doc2_id := v_doc1_id;
        v_doc2_spec := v_doc1_spec;
        v_doc2_room := v_doc1_room;
    END IF;

    -- 5. Đảm bảo có ca trực PUBLISHED cho 5 ngày tới (hôm nay -> +4) để đặt/đổi lịch mượt
    FOR v_d IN 0..4 LOOP
        INSERT INTO shift (doctor_id, room_id, work_date, start_time, end_time, slot_minutes, max_patients, status, work_shift_id)
        SELECT v_doc1_id, v_doc1_room, v_today + v_d, ws.start_time, ws.end_time, 15, 24, 'PUBLISHED', ws.id
        FROM work_shift ws WHERE ws.id = v_ws_morning
        ON CONFLICT (doctor_id, work_date, work_shift_id) DO UPDATE SET status = 'PUBLISHED';

        INSERT INTO shift (doctor_id, room_id, work_date, start_time, end_time, slot_minutes, max_patients, status, work_shift_id)
        SELECT v_doc2_id, v_doc2_room, v_today + v_d, ws.start_time, ws.end_time, 15, 24, 'PUBLISHED', ws.id
        FROM work_shift ws WHERE ws.id = v_ws_afternoon
        ON CONFLICT (doctor_id, work_date, work_shift_id) DO UPDATE SET status = 'PUBLISHED';
    END LOOP;

    -- Thêm 1 ca quá khứ (-5 ngày) cho lịch sử DONE
    INSERT INTO shift (doctor_id, room_id, work_date, start_time, end_time, slot_minutes, max_patients, status, work_shift_id)
    SELECT v_doc1_id, v_doc1_room, v_today - 5, ws.start_time, ws.end_time, 15, 24, 'PUBLISHED', ws.id
    FROM work_shift ws WHERE ws.id = v_ws_morning
    ON CONFLICT (doctor_id, work_date, work_shift_id) DO UPDATE SET status = 'PUBLISHED';

    SELECT id INTO v_shift_today FROM shift WHERE doctor_id = v_doc1_id AND work_date = v_today AND work_shift_id = v_ws_morning LIMIT 1;
    SELECT id INTO v_shift_d2 FROM shift WHERE doctor_id = v_doc1_id AND work_date = v_today + 2 AND work_shift_id = v_ws_morning LIMIT 1;
    SELECT id INTO v_shift_past FROM shift WHERE doctor_id = v_doc1_id AND work_date = v_today - 5 AND work_shift_id = v_ws_morning LIMIT 1;

    -- 6. Sinh đủ 5 trạng thái lịch hẹn cho benhnhan.qa
    -- (a) Hôm nay CHECKED_IN có STT -> hiện Thẻ nổi Ngày đi khám + Mã QR Check-in + Nhắc hẹn
    INSERT INTO appointment (
        booking_code, patient_id, booker_phone, shift_id, start_at, doctor_id,
        is_designated, designation_fee, channel, status, queue_number, checked_in_at,
        reschedule_count, visit_date, work_shift_id, specialty_id, symptoms, booked_by_user_id
    ) VALUES (
        v_code_prefix || '01', v_patient_qa, '0901234500', v_shift_today,
        (v_today + TIME '08:30:00') AT TIME ZONE 'Asia/Ho_Chi_Minh', v_doc1_id,
        TRUE, 150000, 'APP', 'CHECKED_IN', 5, NOW() - INTERVAL '20 minutes',
        0, v_today, v_ws_morning, v_doc1_spec, 'Khám kiểm tra tổng quát định kỳ', v_user_qa
    )
    RETURNING id INTO v_appt_today;

    -- (b) Sắp tới (+2 ngày) BOOKED cho bản thân -> còn nguyên 2/2 lượt đổi & hủy được
    INSERT INTO appointment (
        booking_code, patient_id, booker_phone, shift_id, start_at, doctor_id,
        is_designated, designation_fee, channel, status,
        reschedule_count, visit_date, work_shift_id, specialty_id, symptoms, booked_by_user_id
    ) VALUES (
        v_code_prefix || '02', v_patient_qa, '0901234500', v_shift_d2,
        ((v_today + 2) + TIME '09:00:00') AT TIME ZONE 'Asia/Ho_Chi_Minh', v_doc1_id,
        TRUE, 150000, 'APP', 'BOOKED',
        0, v_today + 2, v_ws_morning, v_doc1_spec, 'Đau mỏi vai gáy, cần tư vấn chuyên khoa', v_user_qa
    )
    RETURNING id INTO v_appt_future;

    -- (c) Đặt hộ người thân (+3 ngày) BOOKED, đã đổi 2/2 lần -> test lọc người thân & khóa nút đổi (AC-13)
    INSERT INTO appointment (
        booking_code, patient_id, patient_name, booker_phone,
        is_designated, designation_fee, channel, status,
        reschedule_count, visit_date, work_shift_id, specialty_id, symptoms, booked_by_user_id
    ) VALUES (
        v_code_prefix || '03', NULL, 'Trần Thị Bình (Mẹ)', '0901234500',
        FALSE, 0, 'APP', 'BOOKED',
        2, v_today + 3, v_ws_afternoon, v_doc2_spec, 'Đặt hộ mẹ khám theo dõi huyết áp', v_user_qa
    )
    RETURNING id INTO v_appt_family;

    -- (d) Lịch sử DONE (-5 ngày)
    INSERT INTO appointment (
        booking_code, patient_id, booker_phone, shift_id, start_at, doctor_id,
        is_designated, designation_fee, channel, status, queue_number,
        checked_in_at, started_at, finished_at,
        reschedule_count, visit_date, work_shift_id, specialty_id, symptoms, booked_by_user_id
    ) VALUES (
        v_code_prefix || '04', v_patient_qa, '0901234500', v_shift_past,
        ((v_today - 5) + TIME '08:00:00') AT TIME ZONE 'Asia/Ho_Chi_Minh', v_doc1_id,
        FALSE, 0, 'WEB', 'DONE', 2,
        ((v_today - 5) + TIME '07:50:00') AT TIME ZONE 'Asia/Ho_Chi_Minh',
        ((v_today - 5) + TIME '08:02:00') AT TIME ZONE 'Asia/Ho_Chi_Minh',
        ((v_today - 5) + TIME '08:18:00') AT TIME ZONE 'Asia/Ho_Chi_Minh',
        0, v_today - 5, v_ws_morning, v_doc1_spec, 'Khám ho, rát họng nhẹ', v_user_qa
    );

    -- (e) Lịch sử CANCELLED (-2 ngày)
    INSERT INTO appointment (
        booking_code, patient_id, booker_phone,
        is_designated, designation_fee, channel, status,
        cancel_reason, cancelled_at,
        reschedule_count, visit_date, work_shift_id, specialty_id, symptoms, booked_by_user_id
    ) VALUES (
        v_code_prefix || '05', v_patient_qa, '0901234500',
        FALSE, 0, 'APP', 'CANCELLED',
        'Bận công tác đột xuất', NOW() - INTERVAL '2 days',
        0, v_today - 2, v_ws_afternoon, v_doc2_spec, 'Khám da liễu định kỳ', v_user_qa
    );

    -- 7. Sinh 3 Thông báo IN_APP chưa đọc kèm payload (appointmentId + bookingCode) để chạm vào mở thẳng chi tiết
    INSERT INTO notification (user_id, channel, content, status, type, ref_id, payload, dedupe_key, created_at)
    VALUES
    (
        v_user_qa, 'IN_APP',
        'Hôm nay bạn có lịch khám (' || v_code_prefix || '01) lúc 08:30. Số thứ tự hiện tại của bạn: STT 5.',
        'SENT', 'PATIENT_CHECKED_IN', v_appt_today,
        jsonb_build_object('appointmentId', v_appt_today, 'bookingCode', v_code_prefix || '01'),
        'qa_mobile_n1_' || v_code_prefix, NOW() - INTERVAL '15 minutes'
    ),
    (
        v_user_qa, 'IN_APP',
        'Đã ghi nhận lịch khám (' || v_code_prefix || '02) sau 2 ngày tới. Bạn có thể đổi lịch tối đa 2 lần nếu bận.',
        'SENT', 'APPOINTMENT_CREATED', v_appt_future,
        jsonb_build_object('appointmentId', v_appt_future, 'bookingCode', v_code_prefix || '02'),
        'qa_mobile_n2_' || v_code_prefix, NOW() - INTERVAL '1 hour'
    ),
    (
        v_user_qa, 'IN_APP',
        'Đã xác nhận lịch đặt hộ cho Trần Thị Bình (Mẹ) — Mã lịch: ' || v_code_prefix || '03.',
        'SENT', 'APPOINTMENT_CREATED', v_appt_family,
        jsonb_build_object('appointmentId', v_appt_family, 'bookingCode', v_code_prefix || '03'),
        'qa_mobile_n3_' || v_code_prefix, NOW() - INTERVAL '3 hours'
    );

    RAISE NOTICE 'QA_SEED_READY|TAG=%|TODAY=%|USER_QA=%|USER_NEW=%', v_code_prefix, v_today, v_user_qa, v_user_new;
END
`$`$;
"@

$sql | & $dockerExe exec -i medischedule-postgres-1 psql -U $pgUser -d $pgDb
if ($LASTEXITCODE -ne 0) {
    throw "Loi khi chay seed-mobile-qa.ps1 (exit=$LASTEXITCODE)"
}
