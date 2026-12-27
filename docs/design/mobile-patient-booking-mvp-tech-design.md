# TECHNICAL DESIGN: Lô 2 — Đăng ký/Hồ sơ, Đặt lịch 3 Bước, Quản lý Lịch hẹn, Mã QR Phiếu hẹn & Thông báo Nhắc hẹn (`mobile-patient-booking-mvp`)

- **Target Component/Layer:** Mobile App (`mobile/` — Flutter `3.47.5`, Dart `3.13.4`, `flutter_riverpod`, `go_router`, `dio`). Không sửa đổi `backend/` hay `web/`.
- **Database Schema Changes:** Không thay đổi (`needs_db_detail: false`). Tái sử dụng 100% CSDL PostgreSQL hiện có thông qua Backend `:8085`.

---

## 1. Architecture & ADR Decisions (First Principles)

1. **Sinh Mã QR chuẩn ISO/IEC 18004 bằng `package:qr` + `CustomPainter` (`MsQrCodeView`):**
   - *Yêu cầu cốt lõi:* Sinh mã QR thật 100% quét được bởi súng quét/camera tại quầy lễ tân (`AC-14`, `GĐ-01`), phẳng tuyệt đối, chạy ổn định trên Android, iOS, Chrome Web (`:5175`) và Widget Test trên Flutter `3.47.5`.
   - *Đánh đổi:* Các wrapper UI cũ đôi khi ghim cứng giới hạn SDK Flutter thấp hơn `3.47.5`; trong khi `qr` (thư viện lõi chính thức của Dart team) thuần Dart 100%, không phụ thuộc native symlink trên Windows.
   - *Quyết định:* Sử dụng `qr` kết hợp `MsQrCodeView` (`CustomPainter` vẽ ma trận module màu `#0F2A33` trên nền `#FFFFFF`, quiet-zone chuẩn `4` modules).
2. **Dịch vụ Nhắc đến giờ hẹn đa nền tảng (`AppointmentReminderService`):**
   - *Yêu cầu cốt lõi:* Tự động lập lịch nhắc trước `24h` và `2h` cho các lịch `BOOKED` / `CHECKED_IN`, cho phép bật/tắt, tự hủy khi bệnh nhân hủy lịch, cập nhật khi đổi lịch và ghim thẻ nổi **"Hôm nay bạn có lịch khám"** (`AC-11`, `AC-12`, `AC-16`, `GĐ-03`).
   - *Quyết định:* Định nghĩa `AppointmentReminderScheduler` trừu tượng hóa lưu trữ & bộ đếm nhắc hẹn trong ứng dụng (tương thích cả Android/iOS lẫn Chrome Web Preview mà không gây lỗi quyền trình duyệt), đồng thời tính toán danh sách các mốc nhắc sắp tới (`24h`, `2h`) theo múi giờ phòng khám `+07:00`.
3. **Tổ chức Feature-first đồng bộ Lô 1 & `web/src/features/`:**
   - Mở rộng `features/auth/` (thêm `register` + `RegisterScreen`).
   - Mở rộng `features/account/` (thêm `PatientProfileModel`, `ProfileRepository`, `ProfileScreen`).
   - Tạo mới `features/booking/` (danh mục `PublicDoctor`, `BookingShift`, `BookingDoctor`, `DesignationFee`, `DoctorRequest`, `BookingWizardScreen` 3 bước, `DoctorsDirectoryScreen`, `DoctorRequestSheet`, `QrPassSheet`).
   - Mở rộng `features/appointments/` (`MyAppointments`, `AppointmentsRepository`, lọc theo `MyPerson`, phân tách Sắp tới / Lịch sử, `CancelAppointmentSheet`, `RescheduleAppointmentSheet`, `TodayAppointmentBanner`).
   - Tạo mới `features/notifications/` (`NotificationItem`, `NotificationsRepository`, `unreadCountProvider`, `NotificationsScreen`, widget `MsNotificationBell`).

---

## 2. Processing Flow / Sequence

### 2.1. Luồng Đăng ký Tài khoản (`AC-01`, `AC-02`)
1. Người dùng mở `/register` từ `LoginScreen` hoặc `AccountTabScreen`.
2. Nhập `fullName`, `email`, `phone`, `password` → Gọi `AuthSessionNotifier.register(...)` → `POST /api/auth/register`.
3. Thành công (`201 TokenResponse`): Lưu `accessToken` vào `TokenStorage`, kiểm tra `role == PATIENT`, cập nhật `AuthSessionState.authenticated(user)` và quay lại màn hình trước.
4. Thất bại (`400`/`409`): Trả `MsApiError` có `fields` (ví dụ `email`, `phone`) và `message` tiếng Việt lên trực tiếp các ô `MsTextField` mà không xóa dữ liệu đã nhập.

### 2.2. Luồng Hồ sơ Bệnh nhân Cá nhân (`AC-03`)
1. Bệnh nhân mở `/account/profile` → `GET /api/patient/profiles/me`.
2. Nếu Backend trả `204 No Content` (body rỗng): Khởi tạo form từ `session.user.fullName` và `session.user.phone` để bệnh nhân lưu tạo hồ sơ lần đầu.
3. Khi bấm **"Lưu hồ sơ"**: Gọi `PUT /api/patient/profiles/me` (`MyProfileBody`). Nếu `bhytNumber` khác rỗng và `bhytRate == null`, hiển thị thẻ thông tin phẳng *"Thẻ BHYT đang chờ quầy lễ tân xác nhận mức hưởng"*.

### 2.3. Luồng Tra cứu Bác sĩ & Wizard Đặt lịch 3 Bước (`AC-04`..`AC-09`, `AC-14`)
1. **Bước 1 (Lịch & Bác sĩ):**
   - Tải song song `GET /api/public/booking/shifts`, `GET /api/public/specialties`, `GET /api/public/designation-fees`.
   - Mặc định chọn ngày hôm nay (dải `14` ngày ngang + nút chọn lịch tháng — `GĐ-02`) và ca khám đầu tiên.
   - Khi có `date` + `shiftId`, tải `GET /api/public/booking/doctors?date=...&shiftId=...&specialtyId=...`.
   - Nếu chọn bác sĩ `d`: tự gán `specialtyId = d.specialtyId` (nếu có) và tra phụ phí chỉ định `fee` theo `d.specialtyId`. Nếu đổi ngày/buổi/khoa khiến bác sĩ không còn trong danh sách trực ca → tự bỏ chọn `doctorUserId` (tránh gửi bác sĩ không trực ở luồng đặt mới).
2. **Bước 2 (Người khám & Triệu chứng):**
   - Nếu `Guest`: bắt buộc nhập `fullName` + `phone`.
   - Nếu `PATIENT`: chọn chip `"Cho bản thân"` (`forOther = false`) hoặc `"Đặt hộ người thân"` (`forOther = true`, bắt buộc `other.fullName`, `other.phone` tùy chọn — để trống dùng SĐT tài khoản).
3. **Bước 3 (Xác nhận & Gửi):**
   - Khách → `POST /api/public/bookings`; Bệnh nhân → `POST /api/bookings`.
   - Giờ khám `startAt` (chuỗi ISO `+07:00`) được trích xuất giờ phòng khám `HH:mm` trực tiếp từ chuỗi/offset `+07:00` để không lệch múi giờ thiết bị.
   - Thành công (`201 WebBookingResult`): Lưu phiếu hẹn gần nhất vào bộ nhớ phiên (hỗ trợ cả Khách mở lại QR ở Tab 2), lập lịch nhắc hẹn `24h`/`2h`, làm mới `myAppointmentsProvider` (nếu là `PATIENT`), và chuyển sang giao diện **Phiếu hẹn thành công + Mã QR Check-in**.
   - Lỗi (`400`/`409`/`429`): Giữ nguyên state 3 bước, hiển thị banner lỗi tiếng Việt và map `fields` về trường tương ứng.

### 2.4. Luồng Quản lý Lịch hẹn, Tự Hủy & Tự Đổi lịch (`AC-10`..`AC-13`)
1. `GET /api/patient/appointments` trả `{cancelBeforeHours, people, items}`.
2. Đồng bộ tự động các `items` có `status` là `BOOKED` / `CHECKED_IN` vào `AppointmentReminderNotifier`.
3. **Hủy lịch (`cancellable == true`):** Nhập `reason` không rỗng → `POST /api/patient/appointments/{id}/cancel` → xóa lịch nhắc của `bookingCode` → làm mới danh sách.
4. **Đổi lịch (`reschedulable == true`, `rescheduleCount < 2`):**
   - Điền sẵn `date` (`max(today, a.visitDate)`), `specialtyId = a.specialtyId`, `doctorUserId = a.doctorUserId`, để trống `workShiftId` nếu đang ở đúng `a.visitDate` và khóa không cho chọn `a.workShiftId` tại `a.visitDate`.
   - **Quy tắc bảo vệ bác sĩ chỉ định (`AC-12`):** Khi đã chọn `date` + `workShiftId` và danh sách bác sĩ trực tải xong, nếu `doctorUserId != null` mà không nằm trong danh sách bác sĩ trực của buổi mới → **KHÔNG tự xóa bác sĩ**, hiển thị cảnh báo màu `warning` và **khóa nút `"Xác nhận đổi"`** cho tới khi bệnh nhân chủ động chọn bác sĩ khác hoặc chọn `"Phòng khám sắp xếp"`.
   - Gửi `POST /api/patient/appointments/{id}/reschedule` → cập nhật mốc nhắc hẹn mới & làm mới danh sách.

### 2.5. Luồng Chuông Thông báo & Thẻ Ngày đi khám (`AC-15`, `AC-16`)
1. Khi `session.isAuthenticated`: `unreadNotificationCountProvider` gọi `GET /api/patient/notifications/unread-count` hiển thị badge trên `MsNotificationBell` ở `AssistantHomeScreen` và `AppointmentsTabScreen`.
2. Mở `/notifications`: gọi `GET /api/patient/notifications?page=0&size=30`. Chạm vào mục chưa đọc hoặc bấm `"Đánh dấu tất cả đã đọc"` gọi `POST /api/patient/notifications/read` với `{ids: [...]}` (`204 No Content`), cập nhật UI và `unreadCount` tức thì.
3. Khi có lịch hẹn `BOOKED` hoặc `CHECKED_IN` có `visitDate == hôm nay (giờ VN)`: hiển thị `TodayAppointmentBanner` ở đầu Tab 1 & Tab 2 với nút mở `QrPassSheet` trong 1 chạm.

---

## 3. API Contract Overview (Tái sử dụng 100% Backend `:8085`)

| Nhóm | Method & Endpoint | Auth | Request / Query chính | Response chính |
|---|---|---|---|---|
| Đăng ký | `POST /api/auth/register` | Public | `{fullName, email, phone, password}` | `201 TokenResponse` |
| Hồ sơ BN | `GET /api/patient/profiles/me` | `PATIENT` | - | `200 MyProfile` hoặc `204` |
| Hồ sơ BN | `PUT /api/patient/profiles/me` | `PATIENT` | `MyProfileBody` | `200 MyProfile` |
| Danh mục BS | `GET /api/public/doctors` | Public | - | `200 PublicDoctor[]` |
| Ca đặt lịch | `GET /api/public/booking/shifts` | Public | - | `200 BookingShift[]` |
| BS trực ca | `GET /api/public/booking/doctors` | Public | `date`, `shiftId`, `specialtyId?` | `200 BookingDoctor[]` |
| Phí chỉ định | `GET /api/public/designation-fees` | Public | - | `200 {specialtyId, fee}[]` |
| Đặt lịch Khách | `POST /api/public/bookings` | Public | `{date, workShiftId, specialtyId?, doctorUserId?, symptoms?, fullName, phone}` | `201 WebBookingResult` |
| Đặt lịch BN | `POST /api/bookings` | `PATIENT` | `{date, workShiftId, specialtyId?, doctorUserId?, symptoms?, other?: {fullName, phone?}}` | `201 WebBookingResult` |
| Yêu cầu BS | `POST /api/public/doctor-requests` / `POST /api/doctor-requests` | Public / `PATIENT` | `{doctorUserId, date, workShiftId, fullName?, phone?, symptoms?}` | `201 DoctorRequestResult` |
| Lịch của tôi | `GET /api/patient/appointments` | `PATIENT` | - | `200 {cancelBeforeHours, people, items}` |
| Tự hủy lịch | `POST /api/patient/appointments/{id}/cancel` | `PATIENT` | `{reason}` | `200 MyAppointment` |
| Tự đổi lịch | `POST /api/patient/appointments/{id}/reschedule` | `PATIENT` | `{date, workShiftId, specialtyId?, doctorUserId?}` | `200 MyAppointment` |
| Đếm TB | `GET /api/patient/notifications/unread-count` | `PATIENT` | - | `200 {count}` |
| Danh sách TB | `GET /api/patient/notifications` | `PATIENT` | `page=0`, `size=30` | `200 Page<NotificationItem>` |
| Đọc TB | `POST /api/patient/notifications/read` | `PATIENT` | `{ids: number[]}` | `204 No Content` |

---

## 4. Permission Model

- **Khách (`Guest`):** Truy cập tự do `/assistant`, `/doctors`, `/booking`, gọi nhóm `/api/public/**` và `/api/auth/register`. Không gọi các endpoint `/api/patient/**` (tránh bắn lỗi `401` thừa khi chưa đăng nhập).
- **Bệnh nhân (`PATIENT`):** Có JWT hợp lệ trong `SecureTokenStorage`; gọi toàn bộ `/api/bookings`, `/api/doctor-requests`, `/api/patient/profiles/me`, `/api/patient/appointments/**`, `/api/patient/notifications/**`.
- **Tài khoản nhân viên (`role != PATIENT`):** Bị chặn ngay từ `AuthSessionNotifier` (Lô 1), không thể dùng app Bệnh nhân gửi request đặt lịch sai vai trò.
- **Thu hồi phiên `401`:** Khi bất kỳ API cần quyền nào trả `401`, `DioClient` tự xóa token, đưa phiên về `Guest` và xóa cache dữ liệu cá nhân (`appointments`, `profile`, `notifications`) để không lộ dữ liệu người dùng trước trên cùng thiết bị.

---

## 5. Risks & Edge Cases

1. **`204 No Content` ở `GET /api/patient/profiles/me` và `POST /api/patient/notifications/read`:**
   - Khi status `204` hoặc `response.data == null` / chuỗi rỗng `''`, repository trả `null` an toàn thay vì ép kiểu `Map<String, dynamic>` gây `TypeError`.
2. **Múi giờ phòng khám `+07:00` khi hiển thị `startAt`:**
   - Trích xuất trực tiếp `HH:mm` từ chuỗi ISO có offset của phòng khám (giống `r.startAt.slice(11, 16)` trên `BookingWidget.tsx`), không dùng `.toLocal()` của máy khách nếu thiết bị đặt sai múi giờ.
3. **Tràn khung chữ (`RenderFlex overflowed`) khi `textScaler = 1.3` trên màn hình hẹp `360dp`:**
   - Toàn bộ thẻ lịch hẹn, thanh tiến trình 3 bước, chip ngày khám và hộp QR đều dùng `Wrap` / `Expanded` / `Flexible`, không khóa `height` cố định trên container có nhiều dòng chữ.
4. **Chống bấm đúp (Double-submit) khi Đặt / Hủy / Đổi lịch:**
   - Khóa nút bằng cờ `isLoading` suốt thời gian `await`, kiểm tra `if (!mounted) return;` sau mọi thao tác bất đồng bộ.

---

## 6. SA Self-Review & Traceability (`AC-01` → `AC-17`)

- `AC-01`, `AC-02` → §2.1 (`RegisterScreen` + `AuthRepository.register` + map `fields`).
- `AC-03` → §2.2 (`ProfileRepository` xử lý `204`, trạng thái chờ xác nhận BHYT).
- `AC-04`, `AC-05` → §2.3 & §3 (`DoctorsDirectoryScreen`, `DoctorRequestSheet`).
- `AC-06`..`AC-09` → §2.3 (`BookingWizardScreen` 3 bước, `designation-fees`, Khách/Bệnh nhân/Đặt hộ, giữ form khi lỗi `400`/`409`/`429`).
- `AC-10`..`AC-13` → §2.4 (`AppointmentsTabScreen`, lọc `people`, `CancelAppointmentSheet`, `RescheduleAppointmentSheet` khóa ca cũ & cảnh báo bác sĩ không trực).
- `AC-14`..`AC-16` → §1 & §2.5 (`MsQrCodeView` / `QrPassSheet`, `MsNotificationBell` / `NotificationsScreen`, `AppointmentReminderNotifier` + `TodayAppointmentBanner`).
- `AC-17` & `GĐ-01`..`GĐ-04` → Đáp ứng đầy đủ, bảo toàn nguyên vẹn giao diện `AssistantHomeScreen` & `LoginScreen`.
