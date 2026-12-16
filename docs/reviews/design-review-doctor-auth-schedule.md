# TECH REVIEW REPORT: Khu Bác sĩ — Lô 2 (`D0-A`, `D0-B`, `D4`)

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — toàn bộ `AC-01`..`AC-16` và `GĐ-01`..`GĐ-05` trong `docs/tasks/doctor-auth-schedule-ba-spec.md` đều có ánh xạ bảng DB (`V41`), API contract và luồng giao diện tương ứng; không phát sinh scope thừa.
- **Kiến trúc & Pattern:** Đạt — giữ đúng đồ thị phụ thuộc một chiều (`auth` ← `clinic` ← `schedule` ← `booking`) bằng `DoctorLoginResolver` và `AppointmentCountProvider`, không gọi chéo repository và giữ nguyên chữ ký constructor của `AuthService` và `WorkScheduleService` đang có unit test.
- **Dữ liệu & API Contract:** Đạt — xử lý gọn khoảng cách giữa `work_assignment` và `shift` sinh lười bằng cách cho phép `shift_request.shift_id` nhận `NULL` và lưu tường minh `(work_date, work_shift_id)` kèm partial unique index `uq_shift_request_pending`.
- **Bảo mật & Phân quyền:** Đạt — token tạm của bước 2FA/kích hoạt có claim `purpose` riêng và bị `JwtAuthFilter` từ chối cho API nghiệp vụ; mã QR TOTP vẽ thành SVG nội bộ không gửi `totp_secret` ra dịch vụ bên ngoài; có giới hạn brute-force 5 lần/5 phút và chống replay `last_totp_step`.

## 2. Danh sách hành động (Action Items)

1. **`JwtService.parse` & `JwtAuthFilter`:** Chỉ trả về `Optional<AuthUser>` cho access token không có claim `purpose` (`c.get("purpose") == null`), còn các token tạm `MFA_CHALLENGE` / `DOCTOR_ACTIVATE` đọc qua hàm `parsePurposeToken(token, expectedPurpose)` riêng biệt.
2. **Hoán đổi `WorkAssignment` khi duyệt `SWAP` trong cùng transaction:** Gọi `assignments.delete(...)` rồi `assignments.flush()` **trước** khi `assignments.save(...)` dòng mới để không vướng unique constraint `uq_work_assignment (work_date, work_shift_id, user_id)` trong trường hợp hoán đổi 2 bác sĩ.
3. **Đổi bác sĩ cho lịch hẹn `BOOKED` của ca báo bận (`R3`):** Khi lịch hẹn ở trạng thái `BOOKED` chưa check-in, chỉ chuyển bác sĩ + ca khám `shift` + giờ khám `startAt` sang bác sĩ đích (hoặc giữ kênh vãng lai nếu có), **không** cấp `queue_number` sớm; chỉ lịch đã `CHECKED_IN` mới cấp `queue_number = max + 1`.
4. **Chuẩn hóa Mã kích hoạt khi so sánh:** Loại bỏ khoảng trắng và dấu gạch nối (`-`), chuyển chữ hoa trước khi băm SHA-256 ở cả bước sinh lẫn bước kiểm tra để bác sĩ nhập `MS-ABCD-2345` hay `msabcd2345` đều khớp.
