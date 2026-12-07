# CHANGE SPEC (Flow C): Thông báo In-App cho bệnh nhân khi Lễ tân xử lý (`reception-notifications`)

- **Trạng thái:** Đã phê duyệt (BA + TL Review inline)
- **Domain:** `notification`, `booking`, `patient`

## 1. Mục tiêu & Delta thay đổi
Khi Lễ tân thực hiện các thao tác tác động trực tiếp tới lịch hẹn hoặc yêu cầu đặt bác sĩ của người dùng (có tài khoản bệnh nhân gắn với hồ sơ hoặc là người đặt hộ), hệ thống tự động tạo thông báo `IN_APP` hiển thị tại chuông thông báo khu `/me/*`:
1. Xếp lịch thành công cho yêu cầu đặt bác sĩ (`DOCTOR_REQUEST_SCHEDULED`)
2. Từ chối yêu cầu đặt bác sĩ (`DOCTOR_REQUEST_REJECTED`)
3. Đổi lịch hẹn hộ khách (`APPOINTMENT_RESCHEDULED`)
4. Đổi bác sĩ cho lượt chờ khám (`APPOINTMENT_REASSIGNED`)
5. Hủy lịch hẹn / hủy lượt khám (`APPOINTMENT_CANCELLED`)

## 2. Quy tắc nghiệp vụ (AC)
- **AC-01 (Schema V40):** Bảng `notification` hỗ trợ các giá trị `type` mới qua migration `V40__notification_reception_types.sql` (sau `V39__pharmacy_ops.sql`).
- **AC-02 (Người nhận & chống trùng):** Tập người nhận gồm `ownerUserId` của hồ sơ bệnh nhân và `bookedByUserId` của lịch hẹn / `bookerUserId` của yêu cầu (gom qua `Set` để tránh gửi 2 thông báo giống nhau nếu 2 ID trùng). Khách vãng lai / chưa liên kết tài khoản (`userIds` rỗng) không tạo bản ghi và không báo lỗi.
- **AC-03 (Nội dung rõ ràng):** Mỗi thông báo ghi rõ mã lịch (nếu có), thời gian / bác sĩ mới hoặc lý do hủy / từ chối, kèm `createdByUserId` của nhân viên thực hiện.
- **AC-04 (Chuông `/me/*`):** Bệnh nhân bấm chuông thấy danh sách mới nhất, nút hành động đi kèm:
  - `FOLLOW_UP` → **Đặt lịch** (giữ nguyên)
  - `APPOINTMENT_RESCHEDULED`, `APPOINTMENT_REASSIGNED`, `APPOINTMENT_CANCELLED`, `DOCTOR_REQUEST_SCHEDULED` → **Xem lịch hẹn** (`/me/appointments`)
  - `DOCTOR_REQUEST_REJECTED` → **Đặt lịch mới** (`/`)

## 3. TL Review (inline — APPROVED)
- Migration `V40` nới `type` lên `VARCHAR(30)` và cập nhật `ck_notification_type` không sửa `V36` đã áp.
- Giao tiếp liên module `booking -> patient` dùng `PatientService.ownerUserIdOf(patientId)`, không gọi chéo repository.
- Giữ constructor cũ ở `AppointmentService` / `DoctorRequestService` để không làm gãy unit test hiện có.
