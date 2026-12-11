# CHANGE SPEC (Flow C): Đồng bộ Lễ tân ↔ Bác sĩ (Điều phối STT, SSE hàng đợi, Tiếp nhận lại & Đặt lịch tái khám)

- **Trạng thái:** Đã phê duyệt (User xác nhận làm trọn gói A + B + C)
- **Domain:** `booking`, `notification`, `admin/reception`, `admin/followup`, `admin/booking`, `admin/layout`, `doctor/layout`

## 1. Mục tiêu & Phạm vi (A + B + C)

Khép kín luồng làm việc của **Lễ tân (`R1`, `R3`, `R4`)** với luồng **Bác sĩ Lô 1 (`D1`, `D3`)** vừa cập nhật, không đụng vào Thu ngân (`billing`):

### Hạng mục A — Tab "Điều phối STT" & Thông báo hàng đợi cho Bác sĩ
1. Migration `V42__notification_queue_reordered.sql`: thêm `'QUEUE_REORDERED'` vào `ck_notification_type`.
2. Backend:
   - `POST /api/reception/appointments/{id}/reorder-queue` (`ADMIN`, `RECEPTIONIST`): hỗ trợ `UP`, `DOWN`, `TOP`, `SET` trên các lượt `CHECKED_IN` trong cùng ca khám (khóa `ClinicShift`, Insert/Shift, khóa cứng `IN_PROGRESS`/`DONE`), gửi thông báo `QUEUE_REORDERED` cho mọi bệnh nhân đổi STT và 1 thông báo tổng hợp cho bác sĩ phụ trách ca.
   - `UserNotificationController` (`/api/notifications`): chuông thông báo chung cho mọi tài khoản đã đăng nhập (luôn giới hạn theo `me.id()`).
3. Frontend:
   - Tab thứ 4 **"Điều phối STT"** (`QueueDispatchTab.tsx`) trong `/admin/reception` với KPI dashboard (`Đang chờ khám`, `Đang khám`, `Đã hoàn tất`, `Chờ quá lâu`), 4 nút thao tác (`Lên`, `Xuống`, `Ưu tiên`, `Đổi STT`) và modal chọn STT đích.
   - Chuông thông báo `StaffNotificationBell` gắn ngay vào sidebar của `DoctorLayout.tsx` (khu `/doctor/*`) và hỗ trợ `'QUEUE_REORDERED'` ở `NotificationBell.tsx` của bệnh nhân.

### Hạng mục B — Đồng bộ Real-time (SSE) & Phối hợp sảnh chờ Lễ tân ↔ Bác sĩ
1. **Phát & Nhận SSE hai chiều (`QueueEventHub`)**:
   - `AppointmentService` gọi `QueueEventHub.broadcastRefresh` sau khi commit ở `checkIn`, `walkIn`, `reassignDoctor`, `cancel` (khi đang `CHECKED_IN`), `reorderQueue`.
   - `ReceptionPage.tsx` lắng nghe SSE `/api/public/queue-display/stream` (`queue-updated`) để tự làm mới dữ liệu lễ tân tức thời khi Bác sĩ gọi số, nhắc loa, chuyển phòng, đánh dấu vắng mặt hoặc hoàn tất khám.
2. **Hiển thị gọi loa (`callCount`) & ca `NO_SHOW` sau check-in**:
   - Mở rộng `QueueRowView` / `QueueItem` trả về `callCount`, `lastCalledAt`, và bao gồm các ca `NO_SHOW` đã từng được cấp `queue_number` trong ngày (cập nhật `noShowCount` trên `DoctorQueueCard`).
   - Trên `ClinicQueueTab` và `QueueDispatchTab`: hiện nhãn `Đang gọi (x/3)` khi `callCount > 0` và hiển thị rõ ca `NO_SHOW` sau gọi số.
3. **Tiếp nhận lại khách quá lượt (`NO_SHOW`) & Lối mở Màn hình gọi số**:
   - Thêm nút **"Tiếp nhận lại"** trên dòng `NO_SHOW` hôm nay ở `TodayCheckInTab` và `ClinicQueueTab`, mở ngay `WalkInDialog` đã điền sẵn SĐT, hồ sơ bệnh nhân, chuyên khoa, bác sĩ và buổi khám.
   - Thêm nút **"Màn hình gọi số"** (`/queue-display`, mở tab mới) trên header `ReceptionPage` và sidebar `AdminLayout` (cho `RECEPTIONIST` / `ADMIN`).
   - Trong `DoctorQueueService.transferDoctor`: gửi thông báo In-App `APPOINTMENT_REASSIGNED` cho bệnh nhân tương tự khi Lễ tân đổi bác sĩ.

### Hạng mục C — Nút "Đặt lịch hộ" trực tiếp trên màn Nhắc tái khám (`/admin/follow-ups`)
1. Mở rộng `CreateBookingModal` hỗ trợ `initialValues` tùy chọn (`phone`, `patientId`, `date`, `specialtyId`, `doctorUserId`).
2. Thêm cột/nút **"Đặt lịch hộ"** trên từng dòng của `FollowUpPage.tsx`: mở `CreateBookingModal` điền sẵn SĐT/bệnh nhân, chuyên khoa, bác sĩ cũ và ngày tái khám (nếu ngày hẹn >= hôm nay, ngược lại hôm nay); sau khi đặt thành công tự invalidate `['reception', 'follow-ups']`.

## 2. Quy tắc kiểm thử & An toàn
- Không sửa các migration đã chạy (`V1`–`V41`); chỉ thêm `V42__notification_queue_reordered.sql`.
- Test tích hợp chạy trên DB tạm `qa_*` và xóa sau khi hoàn tất.
- CSS chỉ dùng biến `var(--ms-*)`, không `box-shadow`, không mã màu cứng.
