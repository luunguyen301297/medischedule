-- Dữ liệu mẫu: phân ca cho bác sĩ đang hoạt động 14 ngày, để chạy thử đặt lịch và trợ lý AI.
-- Ngày tính theo lúc migration chạy (giờ phòng khám); hết 14 ngày thì admin phân tiếp ở màn Lịch làm việc.
-- Xen kẽ để không phải ai cũng trực mọi ca; Chủ nhật chỉ có ca bắt đầu trước 12:00.
INSERT INTO work_assignment (work_date, work_shift_id, user_id)
SELECT day.work_date, ws.id, u.id
FROM (SELECT (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date + n AS work_date, n FROM generate_series(0, 13) AS n) AS day
JOIN work_shift ws ON ws.active
    AND (EXTRACT(ISODOW FROM day.work_date) < 7 OR ws.start_time < TIME '12:00')
    -- Không phân một người vào hai ca trùng giờ
    AND NOT EXISTS (SELECT 1 FROM work_shift o
                    WHERE o.active AND o.id < ws.id AND o.start_time < ws.end_time AND ws.start_time < o.end_time)
JOIN users u ON u.enabled AND (u.id + day.n + ws.id) % 2 = 0
JOIN roles r ON r.id = u.role_id AND r.code = 'DOCTOR'
JOIN staff s ON s.user_id = u.id AND s.active AND s.specialty_id IS NOT NULL
WHERE NOT EXISTS (SELECT 1 FROM work_assignment a JOIN work_shift other ON other.id = a.work_shift_id
                  WHERE a.user_id = u.id AND a.work_date = day.work_date
                    AND other.start_time < ws.end_time AND ws.start_time < other.end_time)
ON CONFLICT ON CONSTRAINT uq_work_assignment DO NOTHING;
