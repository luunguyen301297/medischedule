-- Giới hạn lịch chờ theo SĐT người đặt: `booking.max_pending_per_phone` nay tính cho TỪNG NGÀY KHÁM
-- (2 lịch Đã đặt / ngày khám); không còn giới hạn tổng theo mọi ngày.
UPDATE system_setting
SET description = 'Số lịch chờ tối đa mỗi SĐT trong một ngày khám'
WHERE setting_key = 'booking.max_pending_per_phone';
