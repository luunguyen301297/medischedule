# TECHNICAL DESIGN: Khu Bác sĩ — Lô 2 (`D0-A`, `D0-B`, `D4`)

- **Target Component/Layer:** Fullstack (Backend Spring Boot 3 modular monolith + PostgreSQL/Flyway `V41__doctor_auth_and_schedule.sql` + Frontend React 18 / Ant Design 5 trên `web/src/features/auth`, `web/src/features/doctor`, `web/src/features/admin`).
- **BA Spec:** [`docs/tasks/doctor-auth-schedule-ba-spec.md`](../tasks/doctor-auth-schedule-ba-spec.md) (`Status: Approved`, `AC-01`..`AC-16`, `GĐ-01`..`GĐ-05`).

---

## 1. Database Schema Changes (`V41__doctor_auth_and_schedule.sql`)

Không sửa bất kỳ migration `V1..V40` nào đã chạy. Toàn bộ schema mới được đặt trong `V41__doctor_auth_and_schedule.sql`, đồng bộ 100% với entity JPA để thỏa `spring.jpa.hibernate.ddl-auto: validate`:

1. **Mở rộng bảng `users` (module `auth` — phục vụ `D0-A`, `D0-B`):**
   - `totp_secret VARCHAR(128)`: khóa bí mật TOTP chuẩn Base32 (RFC 4648 / RFC 6238, 20 bytes = 32 ký tự Base32) của tài khoản đã bật 2FA.
   - `totp_enabled BOOLEAN NOT NULL DEFAULT FALSE`: cờ đã bật xác thực 2 lớp TOTP (`FALSE` cho các tài khoản demo/cũ chưa thiết lập — `AC-08`).
   - `totp_pending_secret VARCHAR(128)`: khóa bí mật TOTP tạm trong lúc bác sĩ đang quét QR kích hoạt hoặc tự bật 2FA (chỉ chuyển sang `totp_secret` khi xác thực mã 6 số thành công).
   - `activation_required BOOLEAN NOT NULL DEFAULT FALSE`: `TRUE` khi Admin tạo tài khoản `DOCTOR` mới hoặc bấm cấp lại kích hoạt (`AC-01`, `AC-02`, `AC-09`); các tài khoản hiện có (kể cả `bacsi` demo) giữ `FALSE` (`AC-08`).
   - `activation_code_hash VARCHAR(128)` & `activation_expires_at TIMESTAMPTZ`: bản băm SHA-256 của Mã kích hoạt một lần (hiệu lực 72 giờ — `GĐ-02`), xóa về `NULL` ngay sau khi kích hoạt thành công.
   - `confidentiality_accepted_at TIMESTAMPTZ`: thời điểm bác sĩ ký xác nhận Cam kết bảo mật bệnh án (`AC-03`, `AC-08`).
   - `last_totp_step BIGINT`: bước thời gian TOTP (`epochSeconds / 30`) vừa dùng thành công gần nhất để chống dùng lại cùng một mã 6 số hai lần (replay protection).

2. **Bảng mới `trusted_device` (module `auth` — Ghi nhớ thiết bị 30 ngày `D0-A`, `AC-06`, `AC-07`, `GĐ-04`):**
   - `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`
   - `user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE`
   - `token_hash VARCHAR(64) NOT NULL UNIQUE`: bản băm SHA-256 hex của token thiết bị ngẫu nhiên 256-bit lưu tại trình duyệt máy tính phòng khám.
   - `device_label VARCHAR(160)`: mô tả trình duyệt / máy tính cố định.
   - `expires_at TIMESTAMPTZ NOT NULL`: `created_at + 30 days`.
   - `last_used_at TIMESTAMPTZ`
   - `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`
   - Index `idx_trusted_device_user (user_id, expires_at)`.

3. **Bảng mới `doctor_recovery_request` (module `auth` — Quên mật khẩu / mất thiết bị 2FA `D0-A`, `AC-09`):**
   - `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`
   - `user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE`
   - `login_input VARCHAR(120) NOT NULL`
   - `reason VARCHAR(500) NOT NULL`
   - `status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'RESOLVED', 'DISMISSED'))`
   - `handled_by BIGINT REFERENCES users (id)`
   - `handled_note VARCHAR(500)`
   - `handled_at TIMESTAMPTZ`
   - `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`
   - Index `idx_doctor_recovery_status (status, created_at DESC)`.

4. **Mở rộng bảng `shift_request` (module `schedule` — Đổi ca `SWAP` & Báo bận đột xuất `UNAVAILABLE`, `D4`, `AC-10`..`AC-16`):**
   - Vì Admin phân ca trên bảng `work_assignment` còn bảng `shift` chỉ sinh lười khi có lịch hẹn đầu tiên (mục 4 BA Spec), `shift_request.shift_id` được `ALTER COLUMN shift_id DROP NOT NULL` để bác sĩ gửi được yêu cầu đổi ca / báo bận cho cả những buổi trực chưa có bệnh nhân đặt lịch!
   - Bổ sung các cột định danh chính xác buổi trực gốc & buổi đích:
     - `work_date DATE`: ngày trực gốc (backfill từ `shift.work_date` cho dữ liệu cũ nếu có, sau đó đặt `NOT NULL`).
     - `work_shift_id BIGINT REFERENCES work_shift (id)`: buổi trực gốc (backfill từ `shift.work_shift_id` nếu có).
     - `target_work_date DATE`: ngày đích muốn đổi sang (bắt buộc khi `type = 'SWAP'`).
     - `target_work_shift_id BIGINT REFERENCES work_shift (id)`: buổi làm việc đích muốn đổi sang (bắt buộc khi `type = 'SWAP'`).
     - `target_doctor_id BIGINT REFERENCES staff (id)`: bác sĩ đối ứng tại ca đích nếu chọn hình thức hoán đổi 2 bác sĩ (`NULL` nếu chuyển sang ca trống).
     - `decision_note VARCHAR(500)`: ghi chú khi Admin duyệt/từ chối hoặc khi Lễ tân đánh dấu đã điều phối (`R3`).
     - `handled_by_user_id BIGINT REFERENCES users (id)`: `users.id` của Admin hoặc Lễ tân xử lý (vì Admin có thể không có dòng trong bảng `staff`, trong khi cột cũ `handled_by` trỏ `staff.id` vẫn được điền nếu người xử lý có hồ sơ `staff`).
     - `handled_at TIMESTAMPTZ`: thời điểm xử lý yêu cầu.
   - Mở rộng `CHECK` của `shift_request.status`: `CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'HANDLED', 'CANCELLED'))` (thêm `CANCELLED` khi bác sĩ tự thu hồi yêu cầu đang `PENDING` — `AC-16`).
   - Partial unique index chống gửi trùng 2 yêu cầu `PENDING` trên cùng một buổi trực của một bác sĩ (`AC-11`, `AC-12`):
     `CREATE UNIQUE INDEX uq_shift_request_pending ON shift_request (doctor_id, work_date, work_shift_id) WHERE status = 'PENDING'`.
   - Index tra cứu cho Lễ tân / Admin / lọc đặt lịch:
     `CREATE INDEX idx_shift_request_date_status ON shift_request (work_date, work_shift_id, status)`.

---

## 2. Processing Flow / Sequence & Kiến trúc Module

Đồ thị phụ thuộc module giữ một chiều, không tạo vòng lặp và không vi phạm chữ ký constructor cũ đang có unit test (`AuthServiceTest`, `WorkScheduleServiceTest`):

```
common  ·  system (AuditLogService)
   ^
auth (AuthService, TotpService, DoctorAuthService)
   ^
clinic (ClinicCatalogService: tìm bác sĩ theo Mã bác sĩ BSxxxx / licenseNo)
   ^
schedule (WorkScheduleService, DoctorScheduleService)
   ^
booking (AppointmentService, ReceptionShiftAlertService / ReceptionAppointmentController)
```

> **Lưu ý kiến trúc quan trọng để không tạo vòng lặp `auth <-> clinic`:**
> `clinic` hiện đang phụ thuộc `auth` (`ClinicCatalogService` gọi `AuthService`). Do đó `auth` **không** import `clinic`!
> Để hỗ trợ đăng nhập/kích hoạt bằng **Mã bác sĩ (`BS18`, `BS0018`) hoặc Số chứng chỉ hành nghề (`license_no`)** (`GĐ-01`, `AC-03`, `AC-05`), ta định nghĩa một functional interface nhẹ `DoctorLoginResolver` ngay trong package `vn.medischedule.auth.service` (`Optional<Long> resolveDoctorUserId(String loginToken)`), và `ClinicCatalogService` (hoặc một `@Component` nhỏ trong `clinic`) implement interface đó! Khi `DoctorAuthService` (hoặc `AuthService`) tra cứu định danh đăng nhập không khớp email / SĐT / username trong `users`, nó gọi `List<DoctorLoginResolver>` (Spring tự inject) để phân giải `BS0018` (`staff.id = 18` có role `DOCTOR`) hoặc `staff.license_no` (ignore-case) ra `users.id` sạch sẽ, không có bất kỳ vòng phụ thuộc package nào.

### 2.1. Luồng `A1b`, `D0-B` & `D0-A` — Xác thực Bác sĩ, TOTP RFC 6238 & Thiết bị tin cậy

1. **`TotpService` (thuần Java `javax.crypto.Mac` `HmacSHA1` + bộ mã hóa Base32 RFC 4648 — không thêm thư viện ngoài):**
   - Sinh secret ngẫu nhiên 20 bytes (`SecureRandom`) → chuỗi Base32 32 ký tự không dấu `=`.
   - Dựng URI chuẩn `otpauth://totp/MediSchedule:{account}?secret={secret}&issuer=MediSchedule&algorithm=SHA1&digits=6&period=30`.
   - Sinh ảnh QR SVG (hoặc dùng bộ dựng QR SVG nội bộ gọn nhẹ trên frontend / backend để hiển thị mã QR hoàn toàn offline, không gọi API bên thứ ba như Google Charts để không lộ `totp_secret` ra internet!).
   - Kiểm chứng mã 6 chữ số ở cửa sổ `currentStep - 1 .. currentStep + 1` (`step = epochSeconds / 30`); trả về `matchedStep` để chống replay (`matchedStep > user.lastTotpStep`).

2. **Tạo tài khoản bác sĩ & Cấp lại kích hoạt (`A1b` / `AC-01`, `AC-09`):**
   - Giữ nguyên `AuthService.createUser(...)` để tương thích toàn bộ test cũ.
   - Bổ sung endpoint/luồng tại `AdminUserController` + `DoctorAuthService`:
     - Khi Admin tạo nhân viên ở `/admin/staff` (`POST /api/admin/users`): nếu `role == 'DOCTOR'`, `DoctorAuthService.prepareInitialActivation(user, adminId)` đặt `activationRequired = true`, sinh Mã kích hoạt 10 ký tự (dạng `MS-XXXX-XXXX`, bảng chữ cái không có `0/O/1/I`, hạn 72 giờ), lưu SHA-256 vào `activation_code_hash`, trả về `AdminCreatedUserResponse` (mở rộng `UserResponse` thêm `activationCode`, `activationExpiresAt`, `doctorCode` nếu có).
     - Admin cũng có nút **"Cấp lại mã kích hoạt / Đặt lại 2FA"** (`POST /api/admin/users/{id}/reset-doctor-auth`) trên từng dòng bác sĩ và tại danh sách **Yêu cầu khôi phục 2FA/mật khẩu** (`GET /api/admin/doctor-recovery-requests`, `POST /api/admin/doctor-recovery-requests/{reqId}/resolve`): xóa `totpSecret`, `totpPendingSecret`, đặt `totpEnabled = false`, `lastTotpStep = null`, `activationRequired = true`, xóa toàn bộ `trusted_device` của `userId`, sinh mã kích hoạt 72h mới, ghi `AuditLog` (`DOCTOR_AUTH_RESET`) và trả mã kích hoạt một lần cho Admin sao chép gửi bác sĩ.

3. **Kích hoạt tài khoản bác sĩ lần đầu (`D0-B` / `AC-02`, `AC-03`, `AC-04`):**
   - Bước 1 (`POST /api/auth/doctor/activation/start`): bác sĩ nhập `login` (Mã bác sĩ / chứng chỉ / username / email) + `activationCode`. Backend kiểm tra tài khoản `DOCTOR`, `enabled = true`, `activationRequired = true`, `activationExpiresAt > now`, khớp `sha256(activationCode)` (so sánh hằng thời gian `MessageDigest.isEqual`). Nếu chưa có `totpPendingSecret` thì sinh mới; trả về `activationSessionToken` (JWT ngắn hạn 15 phút với claim `purpose = "DOCTOR_ACTIVATE"`) + `totpSecret` + `otpauthUri` + thông tin bác sĩ (`fullName`, `email`, `doctorCode`) để FE vẽ QR code tại chỗ.
   - Bước 2 (`POST /api/auth/doctor/activation/complete`): nhận `activationSessionToken`, `newPassword` (8–72 ký tự), `totpCode` (6 chữ số), `acceptedConfidentiality` (`true` bắt buộc), tùy chọn `rememberDevice` (`boolean`) + `deviceLabel`. Backend kiểm tra lại `activationRequired == true` & mã kích hoạt chưa bị thu hồi, kiểm tra `totpCode` khớp `totpPendingSecret`, cập nhật `passwordHash`, `totpSecret = totpPendingSecret`, `totpPendingSecret = null`, `totpEnabled = true`, `activationRequired = false`, `activationCodeHash = null`, `activationExpiresAt = null`, `confidentialityAcceptedAt = now`, `lastTotpStep = matchedStep`, `lastLoginAt = now`, ghi `AuditLog` (`DOCTOR_ACCOUNT_ACTIVATED`), cấp `TokenResponse` (kèm `trustedDeviceToken` nếu chọn ghi nhớ).

4. **Đăng nhập phân hệ Bác sĩ 2FA & Ghi nhớ thiết bị 30 ngày (`D0-A` / `AC-05`..`AC-08`):**
   - `POST /api/auth/login` nhận `LoginRequest(login, password, trustedDeviceToken?)` (trường thứ 3 tùy chọn, backward-compatible 100% với JSON `{"login":"...","password":"..."}` và constructor 2 tham số `new LoginRequest(login, password)` cho `AuthServiceTest`!).
   - Phân giải `login`: email → SĐT / username → `DoctorLoginResolver` (`BS0018` / `licenseNo`).
   - Sau khi đúng mật khẩu và `user.isEnabled()`:
     - Nếu `DOCTOR` và `user.isActivationRequired()` → ném `403 DOCTOR_ACTIVATION_REQUIRED` (kèm `fields: { login: ... }` để `LoginPage` tự chuyển sang `/activate-doctor?login=...` — `AC-02`).
     - Nếu `DOCTOR` và `user.isTotpEnabled()`:
       - Kiểm tra `trustedDeviceToken` (nếu client gửi lên): băm SHA-256 tra bảng `trusted_device` theo `user_id` và `expires_at > now`. Nếu hợp lệ → cập nhật `last_used_at = now`, `user.lastLoginAt = now`, trả ngay `TokenResponse` thông thường (bỏ qua TOTP — `AC-06`).
       - Nếu không có thẻ thiết bị hợp lệ → ký một `mfaToken` ngắn hạn 5 phút (HS256 JWT riêng claim `purpose = "MFA_CHALLENGE"` — `JwtAuthFilter` từ chối mọi JWT có claim `purpose != null` nên không bao giờ dùng `mfaToken` để gọi API nghiệp vụ!) và trả về `TokenResponse` với `mfaRequired = true`, `mfaToken = ...`, `accessToken = null` (hoặc phản hồi tương thích trong `TokenResponse`).
     - Ngược lại (mọi vai trò khác hoặc tài khoản `DOCTOR` cũ/demo `bacsi` có `totpEnabled = false`, `activationRequired = false` — `AC-08`) → trả ngay `TokenResponse` chứa `accessToken` như hiện tại! Tất cả 87 test hiện có tiếp tục xanh 100%.
   - Bước xác thực 2FA (`POST /api/auth/login/2fa`): nhận `mfaToken`, `totpCode` (6 số), `rememberDevice` (`boolean`), `deviceLabel`. Giới hạn chống brute-force theo `userId` (tối đa 5 lần sai trong 5 phút qua bộ đếm in-memory/lock; vượt ngưỡng → `429 MFA_LOCKED`, bắt đăng nhập lại — `AC-07`). Nếu đúng `totpCode` và không trùng `lastTotpStep`: cập nhật `lastTotpStep`, `lastLoginAt`, nếu `rememberDevice == true` thì sinh `trustedDeviceToken` (lưu SHA-256 hạn 30 ngày vào `trusted_device`), ghi `AuditLog` (`DOCTOR_2FA_LOGIN`), trả `TokenResponse` đầy đủ.
   - Gửi yêu cầu Quên mật khẩu / mất thiết bị 2FA (`POST /api/auth/doctor/recovery-requests` — public, có chống spam tối đa 1 yêu cầu `PENDING` cho mỗi bác sĩ): ghi `doctor_recovery_request(PENDING)` để Admin thấy huy hiệu tại `/admin/staff` (`AC-09`).
   - Tự bật 2FA cho bác sĩ cũ/demo (`bacsi`) trong khu `/doctor/security` (`AC-08`):
     - `GET /api/doctor/security/2fa`: xem trạng thái 2FA, mã bác sĩ (`BS0018`), thời điểm ký cam kết bảo mật, số thiết bị đang ghi nhớ.
     - `POST /api/doctor/security/2fa/setup`: sinh `totpPendingSecret` + `otpauthUri`.
     - `POST /api/doctor/security/2fa/enable`: xác thực `currentPassword` + `totpCode` + `acceptedConfidentiality = true` → bật `totpEnabled = true`, ghi `AuditLog`.
     - `DELETE /api/doctor/security/trusted-devices`: thu hồi toàn bộ thiết bị 30 ngày của chính mình.

### 2.2. Luồng `D4` — Lịch trực cá nhân, Đổi ca (`SWAP` → `A3`) & Báo bận đột xuất (`UNAVAILABLE` → `R3`)

1. **Lọc bác sĩ báo bận khỏi đặt lịch công khai (`GĐ-05`, `AC-14`, `AC-15`):**
   - Trong `WorkScheduleService.doctorsOnShift(date, shiftId, specialtyId)`: ngoài việc kiểm tra `work_assignment`, loại trừ thêm các bác sĩ có bản ghi `shift_request` loại `UNAVAILABLE` ở trạng thái `PENDING` hoặc `HANDLED` tại `(date, shiftId)` để khách trên trang chủ và lễ tân đặt mới không xếp thêm bệnh nhân vào ca bác sĩ đã báo bận.

2. **Xem lịch làm việc cá nhân bác sĩ (`GET /api/doctor/schedule?from=&to=` — `AC-10`):**
   - `DoctorScheduleService` (trong module `schedule` hoặc điều phối từ `booking`/`schedule` — để đếm số lượng lịch hẹn đã đặt trong từng buổi trực mà không phá ranh giới `schedule` không phụ thuộc `booking`, ta đặt `DoctorScheduleFacadeService` / `DoctorScheduleController` ở `booking` hoặc truyền counter interface như `DoctorLoginResolver`!).
   - Cụ thể: `booking` vốn đã phụ thuộc `schedule` và `clinic`! Đặt `DoctorScheduleService` xử lý bảng `shift_request` + `work_assignment` trong module `schedule`, còn `AppointmentCountProvider` (functional interface trong `schedule`, được `AppointmentService` ở `booking` implement) cung cấp số lịch hẹn đang hoạt động (`BOOKED`, `CHECKED_IN`, `IN_PROGRESS`) theo `(doctorStaffId, from, to)`. Nhờ vậy toàn bộ domain `ShiftRequest` nằm đúng module sở hữu `schedule`, không gọi chéo repository và không tạo vòng phụ thuộc!
   - Trả về cho bác sĩ:
     - Danh sách `workShifts` đang hoạt động (để chọn ca đích khi đổi ca).
     - Danh sách `myAssignments` trong khoảng `[from, to]` (tối đa 42 ngày): `assignmentId`, `date`, `workShiftId`, `workShiftName`, `startTime`, `endTime`, `color`, `roomName`, `specialtyName`, `bookedCount` (số lịch hẹn đang hoạt động), `activeRequest` (yêu cầu `SWAP`/`UNAVAILABLE` gắn buổi đó nếu có).
     - Danh sách `myRequests` gần nhất của bác sĩ (`PENDING`, `APPROVED`, `REJECTED`, `HANDLED`, `CANCELLED`).

3. **Đăng ký đổi ca (`POST /api/doctor/schedule/swap-requests` — `AC-11`, `AC-12`):**
   - Bác sĩ truyền `(sourceDate, sourceWorkShiftId, targetDate, targetWorkShiftId, targetDoctorUserId?, reason)`.
   - Kiểm tra:
     - Bác sĩ có phân ca `work_assignment` tại `(sourceDate, sourceWorkShiftId)`.
     - Cả ca gốc và ca đích không thuộc ngày đã qua, và nếu là hôm nay thì `endTime > LocalTime.now()` (`PAST_OR_ENDED_SHIFT`).
     - Ca đích đang `active == true` và khác `(sourceDate, sourceWorkShiftId)`.
     - Chưa có yêu cầu `PENDING` trên `(doctorStaffId, sourceDate, sourceWorkShiftId)`.
     - Tại `targetDate`: bác sĩ gửi yêu cầu chưa được gán vào `targetWorkShiftId` và không có phân ca nào khác chồng giờ với `targetWorkShift` (trừ trường hợp `targetDate == sourceDate` thì bỏ qua chính ca gốc vì ca gốc sẽ được rời đi!).
     - Nếu `targetDoctorUserId != null` (hoán đổi với bác sĩ khác): bác sĩ đối ứng phải đang hoạt động, đang có phân ca tại `(targetDate, targetWorkShiftId)`, chưa báo bận ở ca đó, và tại `sourceDate` bác sĩ đối ứng chưa có ca nào chồng giờ với `sourceWorkShift` (trừ chính ca đích nếu `sourceDate == targetDate`).
   - Nếu ca khám `shift` tại `(doctorStaffId, sourceDate, sourceWorkShiftId)` đã tồn tại thì gắn `shift`; nếu chưa sinh lười thì để `shift = null`. Lưu `ShiftRequest(SWAP, PENDING)`.

4. **Admin duyệt / từ chối đổi ca tại `/admin/work-schedule` (`AC-13`):**
   - `GET /api/admin/shift-requests?status=&type=` trả danh sách yêu cầu `SWAP` và `UNAVAILABLE` (kèm tên bác sĩ, ca gốc, ca đích, bác sĩ đối ứng, số lịch hẹn đã đặt ở ca gốc `affectedAppointments`, lý do).
   - `POST /api/admin/shift-requests/{id}/approve`:
     - Khóa dòng `ShiftRequest` (`PESSIMISTIC_WRITE`), chỉ duyệt được `type == SWAP` và `status == PENDING`.
     - Kiểm tra lại toàn bộ điều kiện hợp lệ tại thời điểm duyệt: bác sĩ gốc vẫn còn trong `work_assignment` ca gốc, bác sĩ gốc không trùng giờ ở ngày đích, nếu có bác sĩ đối ứng thì bác sĩ đối ứng vẫn còn trong `work_assignment` ca đích và không trùng giờ ở ngày gốc.
     - Cập nhật `work_assignment` trong cùng transaction:
       - Xóa phân ca `(sourceDate, sourceWorkShiftId, requesterUserId)` và thêm `(targetDate, targetWorkShiftId, requesterUserId)`.
       - Nếu có bác sĩ đối ứng: xóa `(targetDate, targetWorkShiftId, targetUserId)` và thêm `(sourceDate, sourceWorkShiftId, targetUserId)`.
     - Đặt `status = APPROVED`, `handledByUserId = admin.id()`, `handledAt = now`, `decisionNote`. Trả về số lịch hẹn ở ca gốc (nếu `> 0`) để giao diện cảnh báo Admin phối hợp Lễ tân điều phối lịch hẹn cũ.
   - `POST /api/admin/shift-requests/{id}/reject`: bắt buộc `note` (lý do từ chối), đặt `status = REJECTED`, giữ nguyên `work_assignment`.

5. **Báo bận đột xuất & Lễ tân điều phối `R3` (`AC-14`, `AC-15`, `AC-16`):**
   - `POST /api/doctor/schedule/unavailable-requests`: bác sĩ truyền `(workDate, workShiftId, reason)`. Kiểm tra bác sĩ có phân ca, ca chưa kết thúc, chưa có yêu cầu `PENDING` trên buổi đó → tạo `ShiftRequest(UNAVAILABLE, PENDING)`. Ngay lập tức `doctorsOnShift` ngừng trả bác sĩ này cho buổi đó (`GĐ-05`).
   - Bác sĩ tự hủy yêu cầu khi còn `PENDING` (`POST /api/doctor/schedule/requests/{id}/cancel` — `AC-16`): khóa dòng, kiểm tra `doctorId == myStaffId` và `status == PENDING` → chuyển `status = CANCELLED`.
   - Phía Lễ tân (`/api/reception/shift-alerts/**` cho `ADMIN` & `RECEPTIONIST` — hiển thị thành Tab 4 **"Bác sĩ báo bận"** kèm huy hiệu đếm số ca `PENDING` trên `/admin/reception`, tương tự Tab 3 "Yêu cầu đặt bác sĩ"):
     - `GET /api/reception/shift-alerts/pending-count` → `{"count": N}` (các yêu cầu `UNAVAILABLE` `PENDING`).
     - `GET /api/reception/shift-alerts?status=PENDING` → danh sách các ca bác sĩ báo bận kèm `affectedAppointmentCount` (số lịch `BOOKED` / `CHECKED_IN` của bác sĩ trong buổi đó).
     - `GET /api/reception/shift-alerts/{id}/appointments` → danh sách `AppointmentRow` đang bị ảnh hưởng (`BOOKED`, `CHECKED_IN`, `IN_PROGRESS`) của bác sĩ báo bận trong ngày + buổi đó, đồng thời trên giao diện Lễ tân cung cấp nút **Đổi bác sĩ cùng buổi** (gọi `POST /api/reception/appointments/{aptId}/reassign` mở rộng hỗ trợ cả `BOOKED` lẫn `CHECKED_IN`!) và nút **Hủy lịch (đã báo khách)** (`POST /api/reception/appointments/{aptId}/cancel`).
     - Mở rộng nhỏ trên `AppointmentService.reassignDoctor`: hiện tại chỉ cho `CHECKED_IN` của hôm nay; bổ sung hàm điều phối `reassignForUnavailableDoctor` (hoặc cho phép `reassignDoctor` xử lý cả lịch `BOOKED` trên ngày của buổi báo bận: giữ nguyên trạng thái `BOOKED` khi chuyển sang slot trống của bác sĩ đích cùng buổi, còn nếu đã `CHECKED_IN` thì cấp STT mới như cũ) để Lễ tân điều phối được cả ca báo bận hôm nay lẫn ngày mai!
     - `POST /api/reception/shift-alerts/{id}/handle`: nhận `{ force?: boolean, note?: string }`. Khóa dòng `ShiftRequest`, kiểm tra `type == UNAVAILABLE` và `status == PENDING`. Đếm số lịch hẹn `BOOKED` / `CHECKED_IN` / `IN_PROGRESS` còn gắn với bác sĩ báo bận trong buổi đó:
       - Nếu còn lịch tồn đọng (`remaining > 0`) mà `force != true` hoặc `note` trống → ném `409 UNHANDLED_APPOINTMENTS_REMAIN` báo rõ còn bao nhiêu bệnh nhân chưa điều phối (`AC-16`).
       - Nếu `remaining == 0` (hoặc Lễ tân tích xác nhận ghi chú phương án xử lý `force = true` + `note` không rỗng): chuyển `status = HANDLED`, lưu `handledByUserId`, `handledAt`, `decisionNote`, và gỡ dòng `work_assignment` của bác sĩ tại `(workDate, workShiftId)` nếu `workDate >= today` (`AC-15`).

---

## 3. API Contract Overview

| Nhóm | Method & Path | Quyền | Mục đích |
|---|---|---|---|
| Auth (`D0-A`) | `POST /api/auth/login` | Public | Đăng nhập (hỗ trợ Mã bác sĩ `BSxxxx` / `licenseNo` / username / email / SĐT + `trustedDeviceToken` tùy chọn; trả token ngay hoặc `mfaRequired` + `mfaToken`, hoặc `403 DOCTOR_ACTIVATION_REQUIRED`) |
| Auth (`D0-A`) | `POST /api/auth/login/2fa` | Public (`mfaToken`) | Xác thực mã TOTP 6 số + tùy chọn ghi nhớ thiết bị 30 ngày |
| Auth (`D0-A`) | `POST /api/auth/doctor/recovery-requests` | Public | Bác sĩ gửi yêu cầu Quên mật khẩu / mất thiết bị 2FA cho Admin |
| Kích hoạt (`D0-B`) | `POST /api/auth/doctor/activation/start` | Public | Kiểm tra định danh + Mã kích hoạt 1 lần, sinh QR/secret TOTP |
| Kích hoạt (`D0-B`) | `POST /api/auth/doctor/activation/complete` | Public (`activationSessionToken`) | Đặt mật khẩu mới + xác thực TOTP + ký cam kết bảo mật bệnh án |
| Bảo mật BS (`D0-A`) | `GET /api/doctor/security/2fa` | `DOCTOR`, `ADMIN` | Xem trạng thái 2FA, mã bác sĩ, cam kết bảo mật & số thiết bị tin cậy |
| Bảo mật BS (`D0-A`) | `POST /api/doctor/security/2fa/setup` | `DOCTOR` | Khởi tạo QR TOTP cho tài khoản bác sĩ cũ/demo chưa bật 2FA |
| Bảo mật BS (`D0-A`) | `POST /api/doctor/security/2fa/enable` | `DOCTOR` | Xác nhận mật khẩu + mã TOTP + cam kết bảo mật để bật 2FA |
| Bảo mật BS (`D0-A`) | `DELETE /api/doctor/security/trusted-devices` | `DOCTOR` | Thu hồi toàn bộ thiết bị đã ghi nhớ 30 ngày của bản thân |
| Admin Auth (`A1b`) | `POST /api/admin/users` | `ADMIN` | Tạo tài khoản (với `DOCTOR` tự động sinh Mã kích hoạt 72h trả về 1 lần) |
| Admin Auth (`A1b`) | `POST /api/admin/users/{id}/reset-doctor-auth` | `ADMIN` | Cấp lại Mã kích hoạt mới, xóa TOTP cũ & thu hồi mọi thiết bị 30 ngày |
| Admin Auth (`D0-A`) | `GET /api/admin/doctor-recovery-requests?status=` | `ADMIN` | Danh sách yêu cầu khôi phục mật khẩu / 2FA của bác sĩ |
| Admin Auth (`D0-A`) | `POST /api/admin/doctor-recovery-requests/{id}/resolve` | `ADMIN` | Xử lý yêu cầu (cấp lại mã kích hoạt hoặc từ chối kèm ghi chú) |
| Lịch BS (`D4`) | `GET /api/doctor/schedule?from=&to=` | `DOCTOR`, `ADMIN` | Lịch trực cá nhân theo tuần/tháng + số lịch hẹn + yêu cầu đổi ca/báo bận |
| Lịch BS (`D4`) | `GET /api/doctor/schedule/swap-candidates?date=&workShiftId=` | `DOCTOR`, `ADMIN` | Danh sách bác sĩ đang trực ở ca đích để chọn hoán đổi ca |
| Lịch BS (`D4`) | `POST /api/doctor/schedule/swap-requests` | `DOCTOR` | Gửi yêu cầu đổi ca `SWAP` (ca trống hoặc hoán đổi bác sĩ) |
| Lịch BS (`D4`) | `POST /api/doctor/schedule/unavailable-requests` | `DOCTOR` | Gửi báo bận đột xuất `UNAVAILABLE` (chuyển thẳng Lễ tân `R3`) |
| Lịch BS (`D4`) | `POST /api/doctor/schedule/requests/{id}/cancel` | `DOCTOR` | Bác sĩ thu hồi yêu cầu khi còn `PENDING` |
| Admin Lịch (`A3`) | `GET /api/admin/shift-requests?status=&type=` | `ADMIN` | Danh sách yêu cầu đổi ca & cảnh báo báo bận trên màn Lịch làm việc |
| Admin Lịch (`A3`) | `POST /api/admin/shift-requests/{id}/approve` | `ADMIN` | Duyệt yêu cầu `SWAP` → tự động cập nhật `work_assignment` |
| Admin Lịch (`A3`) | `POST /api/admin/shift-requests/{id}/reject` | `ADMIN` | Từ chối yêu cầu `SWAP` kèm lý do |
| Lễ tân (`R3`) | `GET /api/reception/shift-alerts/pending-count` | `ADMIN`, `RECEPTIONIST` | Số ca bác sĩ báo bận chờ điều phối (huy hiệu Tab 4 Lễ tân) |
| Lễ tân (`R3`) | `GET /api/reception/shift-alerts?status=` | `ADMIN`, `RECEPTIONIST` | Danh sách các ca bác sĩ báo bận |
| Lễ tân (`R3`) | `GET /api/reception/shift-alerts/{id}/appointments` | `ADMIN`, `RECEPTIONIST` | Danh sách lịch hẹn bị ảnh hưởng trong buổi báo bận |
| Lễ tân (`R3`) | `POST /api/reception/appointments/{id}/reassign-booked` | `ADMIN`, `RECEPTIONIST` | Đổi bác sĩ cho lịch hẹn `BOOKED` (hoặc `CHECKED_IN`) của ca báo bận |
| Lễ tân (`R3`) | `POST /api/reception/shift-alerts/{id}/handle` | `ADMIN`, `RECEPTIONIST` | Đánh dấu đã điều phối `HANDLED` & gỡ phân ca bác sĩ báo bận |

---

## 4. Giao diện Frontend (`web/src`)

Tuân thủ tuyệt đối quy ước UI dự án: chỉ dùng biến màu `var(--ms-*)`, không mã màu cứng, không `box-shadow`, control tự viết trong `Form.Item` nhận đủ `id` / `value` / `onChange`, import liên feature chỉ qua `index.ts`.

1. **`web/src/features/auth`:**
   - Mở rộng `LoginPage.tsx`:
     - Hỗ trợ 2 bước ngay trên trang đăng nhập: khi `login` trả `mfaRequired: true`, chuyển mượt sang khung **Xác thực 2 lớp TOTP** (nhập mã 6 số Google Authenticator + checkbox *"Ghi nhớ thiết bị này 30 ngày (chỉ dùng cho máy tính cố định tại phòng khám)"* + nút quay lại); lưu token thiết bị tin cậy theo tài khoản vào `localStorage` (`ms_trusted_devices`).
     - Khi backend trả `DOCTOR_ACTIVATION_REQUIRED`, hiện thông báo rõ ràng và nút/chuyển hướng sang `/activate-doctor?login=...`.
     - Thêm liên kết **" Bác sĩ: Kích hoạt lần đầu"** và **"Quên mật khẩu / Mất thiết bị 2FA?"** (mở dialog gửi yêu cầu khôi phục cho Admin).
   - Trang mới `ActivateDoctorPage.tsx` (gắn route công khai `/activate-doctor` trong `web/src/app/router.tsx`):
     - Bước 1: Nhập Mã bác sĩ / Email / Tên đăng nhập + Mã kích hoạt do Admin cấp.
     - Bước 2: Đặt mật khẩu mới + hiển thị **Mã QR SVG nội bộ** (dựng bằng thuật toán QR chuẩn ngay trên client/server không gọi mạng ngoài) kèm khóa Base32 sao chép được để nhập Google Authenticator + ô nhập mã TOTP 6 số + khung nội dung & checkbox **Cam kết bảo mật bệnh án** + tùy chọn ghi nhớ thiết bị 30 ngày.

2. **`web/src/features/doctor`:**
   - Cập nhật `DoctorLayout.tsx` & `DoctorRoutes.tsx`:
     - Thêm mục menu **"Lịch trực & Báo bận"** (`/doctor/schedule`) và **"Bảo mật 2FA"** (`/doctor/security`).
   - Trang mới `SchedulePage.tsx` (`/doctor/schedule` — `D4`):
     - Chế độ xem **Tuần** / **Tháng** (nút Trước / Hôm nay / Sau), thẻ từng buổi trực hiển thị tên ca, giờ ca, phòng khám, số lịch hẹn đã đặt, nhãn trạng thái yêu cầu (`Chờ duyệt đổi ca`, `Đã báo bận`, ...) cùng 2 nút thao tác nhanh **"Đăng ký đổi ca"** và **"Báo bận đột xuất"** trên từng buổi trực chưa qua.
     - Bảng lịch sử các yêu cầu đổi ca / báo bận của tôi kèm nút **"Thu hồi"** khi còn `PENDING`.
     - Modal `SwapRequestModal.tsx` (chọn ngày đích, ca đích, chế độ Ca trống hoặc Hoán đổi với bác sĩ đang trực ca đích, nhập lý do) & `UnavailableModal.tsx` (hiển thị cảnh báo số bệnh nhân đã đặt trong buổi đó + nhập lý do khẩn cấp chuyển sang Lễ tân `R3`).
   - Trang mới `SecurityPage.tsx` (`/doctor/security` — `D0-A`, `AC-08`):
     - Hiển thị Mã bác sĩ (`BSxxxx`), trạng thái 2FA TOTP, thời điểm ký Cam kết bảo mật bệnh án, nút thiết lập 2FA bằng mã QR cho tài khoản cũ/demo (`bacsi`) chưa bật 2FA, và nút thu hồi các thiết bị đã ghi nhớ 30 ngày.

3. **`web/src/features/admin`:**
   - `StaffPage.tsx`:
     - Khi tạo tài khoản vai trò `DOCTOR`, modal kết quả hiển thị nổi bật **Mã bác sĩ**, **Tên đăng nhập/Email** và **Mã kích hoạt lần đầu (hạn 72h)** kèm nút sao chép & đường dẫn `/activate-doctor`.
     - Thêm nút thao tác **"Cấp lại kích hoạt / Đặt lại 2FA"** cho tài khoản `DOCTOR` và thanh cảnh báo / modal xử lý **Yêu cầu khôi phục mật khẩu / 2FA từ bác sĩ** (có huy hiệu số yêu cầu `PENDING`).
   - `WorkSchedulePage.tsx`:
     - Thêm khu vực / ngăn kéo **"Yêu cầu đổi ca & Cảnh báo báo bận"** (kèm huy hiệu số yêu cầu `SWAP` đang `PENDING`): Admin bấm **Duyệt** (tự động đổi `work_assignment` và tải lại lưới lịch) hoặc **Từ chối** kèm lý do; các ca bác sĩ báo bận `UNAVAILABLE` cũng hiển thị cảnh báo trực quan ngay trên lịch.
   - `ReceptionPage.tsx` + `DoctorUnavailableTab.tsx`:
     - Thêm Tab 4 **"Bác sĩ báo bận"** kèm huy hiệu số ca `UNAVAILABLE` đang `PENDING`.
     - Mở từng ca báo bận để xem danh sách lịch hẹn bị ảnh hưởng (`BOOKED`, `CHECKED_IN`), bấm **Đổi bác sĩ** hoặc **Hủy lịch** ngay tại chỗ, rồi bấm **"Đánh dấu đã điều phối"**.

---

## 5. Permission Model

- **Public endpoints (`SecurityConfig`):** Mở có chủ đích cho `/api/auth/login`, `/api/auth/login/2fa`, `/api/auth/register`, `/api/auth/doctor/activation/**`, `/api/auth/doctor/recovery-requests`.
- **Tách biệt mục đích JWT (`JwtService`):**
  - Access JWT thông thường không có claim `purpose` (hoặc `purpose = null`).
  - Token tạm cho bước 2FA (`purpose = "MFA_CHALLENGE"`, TTL 5 phút) và bước kích hoạt (`purpose = "DOCTOR_ACTIVATE"`, TTL 15 phút) **bị `JwtAuthFilter` từ chối** khi gọi bất kỳ API đăng nhập nào khác! Kẻ tấn công có mật khẩu nhưng chưa qua TOTP tuyệt đối không thể dùng `mfaToken` để gọi `/api/doctor/**` hay `/api/auth/me`.
- **Method Security (`@PreAuthorize`):**
  - `/api/doctor/schedule/**`: `@PreAuthorize("hasAnyRole('DOCTOR','ADMIN')")` cho thao tác xem; thao tác gửi/hủy yêu cầu đổi ca/báo bận và bật 2FA cá nhân yêu cầu hồ sơ bác sĩ của chính tài khoản đăng nhập (`requireDoctorStaff(me.id())`).
  - `/api/reception/shift-alerts/**` & `/api/reception/appointments/{id}/reassign-booked`: `@PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")`.
  - `/api/admin/**`: khóa ở cả `SecurityConfig` (`hasRole("ADMIN")`) và `@PreAuthorize("hasRole('ADMIN')")`.

---

## 6. Risks & Edge Cases

1. **Tấn công Brute-force & Replay mã TOTP (`AC-07`):**
   - Mỗi `userId` bị giới hạn tối đa 5 lần nhập sai TOTP trong 5 phút; quá ngưỡng sẽ khóa xác thực 2FA tạm thời 5 phút (`429 MFA_TOO_MANY_ATTEMPTS`).
   - Lưu `last_totp_step` trên `users`: một mã TOTP 6 số trong chu kỳ 30 giây đã dùng thành công sẽ bị từ chối nếu gửi lại lần thứ hai (`matchedStep <= lastTotpStep`).
2. **Không lộ khóa bí mật TOTP ra mạng ngoài:**
   - Tuyệt đối không dùng URL dịch vụ tạo ảnh QR bên ngoài (như `chart.googleapis.com` hay `api.qrserver.com`). Mã QR được sinh thành SVG hoàn toàn nội bộ (server-side hoặc client-side pure TypeScript/Java) từ chuỗi `otpauth://`.
3. **Tương thích ngược với tài khoản `bacsi` và 87 test hiện có (`AC-08`):**
   - `activation_required` và `totp_enabled` đều mặc định `FALSE` trong `V41`, nên `bacsi` và các bác sĩ tạo bởi `AuthService.createUser` trong test cũ vẫn đăng nhập nhận `accessToken` ngay lập tức; chỉ khi tạo bác sĩ qua API quản trị `AdminUserController` (hoặc bật 2FA / reset doctor auth) thì cờ mới bật.
4. **Đua tranh (Race Condition) khi gửi yêu cầu đổi ca/báo bận hoặc khi Admin duyệt `SWAP` (`AC-12`, `AC-13`):**
   - Partial unique index `uq_shift_request_pending` chặn hai click đồng thời tạo 2 yêu cầu `PENDING` cho cùng buổi trực (bắt `DataIntegrityViolationException` → `409 SHIFT_REQUEST_EXISTS`).
   - Khi Admin duyệt `SWAP`, khóa dòng `ShiftRequest` (`PESSIMISTIC_WRITE`), kiểm tra lại sự tồn tại của `WorkAssignment` gốc/đích và kiểm tra chồng giờ trước khi hoán đổi; nếu giữa lúc chờ duyệt Admin đã sửa tay bảng phân ca khiến điều kiện không còn đúng → trả `409 SWAP_CONFLICT` rõ ràng.
5. **Hoán đổi 2 ca trong cùng một ngày (`sourceDate == targetDate`):**
   - Khi kiểm tra chồng giờ cho bác sĩ gửi yêu cầu (và bác sĩ đối ứng), phải **loại trừ chính phân ca đang được rời đi** trong ngày đó để không báo nhầm lỗi trùng giờ khi một ca trong ngày được đổi sang ca khác không chồng giờ.
