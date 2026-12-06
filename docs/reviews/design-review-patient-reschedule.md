# TECH REVIEW REPORT: Bệnh nhân tự đổi lịch hẹn (Flow C)

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1
- **Spec:** `docs/tasks/patient-reschedule-ba-spec.md` (đã phê duyệt 30/11/2026)
- **Phase kế:** `dev` (không cần contract-detail: 1 endpoint mới + 2 field đọc, không đổi schema)

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ hướng làm:** Đạt. AC-01…AC-16 đều map vào các mục ở §2. GĐ-01…GĐ-09 theo đúng.
- **Kiến trúc & Pattern:** Đạt nếu theo Action Item 2: tái dùng logic xếp lịch của `AppointmentService.place()`, không chép.
- **Dữ liệu & API Contract:** Không đổi schema (`appointment.reschedule_count` có sẵn, CHECK 0..2). API: thêm
  `POST /api/patient/appointments/{id}/reschedule`; thêm field đọc vào `MyAppointment` và `AppointmentRow`.
- **Bảo mật & Phân quyền:** Đạt — cùng phạm vi và thứ tự kiểm như hủy của bệnh nhân (`cancelByPatient`).

## 2. Danh sách hành động (Action Items) — Dev bắt buộc theo

1. **API** (`PatientAppointmentController`, `@PreAuthorize("hasRole('PATIENT')")`):
   `POST /api/patient/appointments/{id}/reschedule` body `PatientRescheduleRequest {date (NotNull), workShiftId (NotNull),
   specialtyId?, doctorUserId?}` → trả `MyAppointment` mới. Lỗi: 404 `APPOINTMENT_NOT_FOUND` (ngoài phạm vi), 409
   `NOT_CANCELLABLE` → dùng mã riêng `NOT_RESCHEDULABLE` "Lịch đã thay đổi trạng thái, vui lòng tải lại", 409
   `RESCHEDULE_LIMIT` (AC-02), 409 `RESCHEDULE_TOO_LATE` (AC-03), 400 `SAME_SCHEDULE` "Lịch mới trùng lịch hiện tại"
   (AC-09), các lỗi sẵn có của đặt lịch (`SLOT_INVALID`, `SHIFT_ENDED`, `SPECIALTY_INVALID`, `DOCTOR_FULL`, `SHIFT_FULL`,
   `SLOT_TAKEN`, `TOO_MANY_PENDING`…).
2. **Không chép logic đặt lịch.** Tách phần "xếp ngày/buổi/bác sĩ/giờ vào một `Appointment`" trong `place()` thành hàm
   riêng (vd. `assignSchedule(Appointment a, LocalDate date, Long workShiftId, Long specialtyId, Long doctorUserId)`:
   kiểm khoảng ngày + buổi mở + buổi hôm nay đã kết thúc + chuyên khoa hoạt động, khóa/tạo ca khám, xếp giờ trống sớm
   nhất, set `visitDate/workShiftId/shiftId/doctorId/specialtyId/startAt/designated`; không chọn bác sĩ thì xóa
   `shiftId/doctorId/startAt`, `designated=false`). `place()` và đổi lịch cùng gọi hàm này. Hành vi đặt mới của khách,
   bệnh nhân, lễ tân phải giữ nguyên — test hiện có của `AppointmentServiceTest`, `WebBookingIntegrationTest`,
   `AppointmentIntegrationTest` phải xanh không sửa assertion.
3. **Thứ tự kiểm trong `rescheduleByPatient(userId, id, req)` (`@Transactional`):** `lockById` → phạm vi (404, cùng điều
   kiện `cancelByPatient`) → trạng thái BOOKED (409) → `rescheduleCount < 2` (409) → hạn giờ theo `cancelDeadline` hiện có
   (409; mốc là giờ hẹn/đầu buổi của lịch HIỆN TẠI) → trùng lịch hiện tại (400) → `assignSchedule` → khóa SĐT + giới hạn
   theo ngày khám mới **không tính chính lịch này** (thêm query `countPendingOnExcluding(phone, date, id)` hoặc tham số
   loại trừ; đặt mới vẫn dùng `countPendingOn`) → `rescheduleCount++` → `saveFlushCatchingSlotTaken`. Mọi lỗi ném
   exception để transaction rollback → lần đổi lỗi không tính (GĐ-06). Thứ tự khóa: dòng lịch → ca khám → SĐT; ghi chú
   trong Javadoc.
4. **Trùng lịch hiện tại (AC-09):** so `visitDate`, `workShiftId` và (`doctorUserId` khi có chọn bác sĩ; ngược lại lịch
   hiện tại không có bác sĩ và cùng `specialtyId`). Lịch hiện tại có bác sĩ mà lần đổi không chọn bác sĩ → khác (chuyển
   sang chưa xếp), không chặn.
5. **Đọc:** `MyAppointment` thêm `rescheduleCount`, `reschedulable` (= BOOKED && còn hạn && count < 2; tính bằng cùng hàm
   deadline như `cancellable`). `AppointmentRow` (lễ tân) thêm `rescheduleCount`; danh sách `/admin/bookings`
   (`web/src/features/admin/booking/BookingPage.tsx`) hiện "Đã đổi lịch N lần" khi N > 0 (AC-15).
6. **Web bệnh nhân:** `components/RescheduleDialog.tsx` trong `features/patient`; dữ liệu chọn buổi/bác sĩ dùng
   `bookingApi.shifts` / `bookingApi.doctors` và chuyên khoa của landing — import qua `@/features/landing` (export thêm
   `bookingApi` + type ở `index.ts` nếu chưa có), không import sâu. Ngày: hôm nay → 6 ngày tới như `BookingWidget`. Thẻ
   lịch (`AppointmentCard`): nút "Đổi lịch" + "Còn N lần đổi lịch"; khóa kèm lý do theo AC-02/AC-03. Thành công →
   `message.success` nêu ngày/buổi/giờ/bác sĩ mới, invalidate `['patient','appointments']`. Lỗi → `errorMessage`.
   Không box-shadow, màu `var(--ms-*)`, mobile một cột (AC-16).
7. **Test bắt buộc:** unit `rescheduleByPatient` (6 nhánh của mục 3 + trùng lịch + chuyển có bác sĩ ↔ không bác sĩ +
   giới hạn theo ngày không tính chính lịch); integration qua HTTP: đổi thành công giữ mã lịch, giờ cũ trống lại (bác sĩ cũ
   đặt được giờ đó), lỗi kín lịch không tăng `reschedule_count`, đổi lần 3 bị chặn, ngoài phạm vi 404, role RECEPTIONIST
   403. Hồi quy: đặt mới 3 kênh, đặt hộ lễ tân, hủy bệnh nhân/lễ tân.
8. **Tài liệu:** cập nhật `docs/modules.md` (booking: đổi lịch của bệnh nhân).
