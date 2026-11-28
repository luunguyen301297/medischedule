# TECH REVIEW REPORT: Màn Lễ tân — Tiếp đón check-in, khách vãng lai, hàng đợi và xử lý yêu cầu đặt bác sĩ

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — đầy đủ 24 AC (AC-01..AC-24) và 5 Giả định (GĐ-01..GĐ-05); ranh giới không chạm `emr` và `/admin/doctor` được đảm bảo.
- **Kiến trúc & Pattern:** Đạt — tuân thủ ranh giới module (`booking`, `patient`, `schedule`), thứ tự khóa cố định `appointment → shift` chống deadlock, tính `waitedMinutes` trên server theo `Clock`.
- **Dữ liệu & API Contract:** Đạt — `V21__reception_desk.sql` chỉ thêm index unique `uq_appointment_shift_queue` và cột xử lý trên `doctor_request`, không sửa V1–V20 (`needs_db_detail: false`, `needs_api_detail: false`).
- **Bảo mật & Phân quyền:** Đạt — toàn bộ endpoint dưới `/api/reception/**` khóa `@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")`.

## 2. Danh sách hành động (Action Items)

1. **#1 (AC-03 — Lọc theo buổi làm việc):** Bổ sung tham số tùy chọn `workShiftId` vào `GET /api/reception/appointments` và `AppointmentRepository.ROW_FILTER` (`AND (:workShiftId = 0 OR a.work_shift_id = :workShiftId)`); giữ overload 7 tham số trên `AppointmentService.list` để không làm gãy test cũ.
2. **#2 (AC-04/06/13 — Đọc giờ buổi cho lịch đã đặt):** Thêm `WorkScheduleService.shiftInfo(workShiftId)` (không lọc `active=true`) để kiểm giờ bắt đầu/kết thúc buổi khi Check-in lịch đã có bác sĩ hoặc đánh dấu `NO_SHOW`, tránh lỗi giả `SHIFT_INVALID` nếu admin tắt ca sau khi khách đặt; chỉ gọi `activeShift` khi tạo mới `WALK_IN` hoặc gán bác sĩ mới.
3. **#3 (AC-05/19 — Chọn ô giờ đang diễn ra cuối ca):** Thêm cờ tùy chọn `includeCurrent` (mặc định `false`) vào `GET /api/reception/slots` và bước kiểm giờ của Check-in / Đổi bác sĩ hôm nay: khi `includeCurrent=true`, chấp nhận ô giờ có `slot_start + slot_minutes > now` để lễ tân vẫn xếp được khách vào ô giờ cuối ca nếu còn trống.
4. **#4 (AC-11/12 — Tránh hỏng Transaction khi kiểm trùng CCCD):** Trong `PatientService`, kiểm trước `existsByNationalId` / `existsByNationalIdAndIdNot` trước khi flush để trả 409 `NATIONAL_ID_EXISTS` mà không làm abort transaction đang giữ khóa của `checkIn`/`walkIn`. Giữ constructor 6 tham số trên `PatientLite` cho test hiện có.
5. **#5 (AC-09 — Không đếm `WALK_IN` và `NO_SHOW` vào trần slot):** Tách query đếm lịch chiếm slot trong ca (`status NOT IN ('CANCELLED', 'NO_SHOW') AND channel <> 'WALK_IN'`) để khách vãng lai không bao giờ làm khóa ô giờ hẹn online.
