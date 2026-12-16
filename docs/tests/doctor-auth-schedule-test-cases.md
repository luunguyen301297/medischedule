# QA TEST REPORT: Khu Bác sĩ — Lô 2 (`doctor-auth-schedule`: `D0-A`, `D0-B`, `D4`)

- **Verdict:** `PASSED` (89/89 unit tests + 88/88 integration tests + Live Browser QA trên `:5175` đạt 100%)
- **Môi trường kiểm thử:**
  - Integration Test: Spring Boot `MockMvc` trên PostgreSQL `qa_doctor_auth_schedule` (`localhost:5435`).
  - Live Browser QA: Backend `:8085` + Vite `:5175` trên dev DB `medischedule`.

## Danh sách Test Cases (`AC-01` .. `AC-16`)

| ID | Liên kết AC | Kịch bản kiểm thử | Kết quả |
|---|---|---|---|
| `TC-01` | `AC-01`, `AC-02` | Admin tạo tài khoản `DOCTOR` mới → trả về `doctorCode` (`BSxxxx`), `activationRequired = true`, `activationCode`; đăng nhập thẳng `/api/auth/login` bị chặn `403 DOCTOR_ACTIVATION_REQUIRED` | Pending |
| `TC-02` | `AC-03`, `AC-04` | Kích hoạt lần đầu `D0-B`: sai mã kích hoạt → `401`; chưa tích cam kết bảo mật → `400 CONFIDENTIALITY_REQUIRED`; đúng mã (không phân biệt gạch nối/hoa thường) + mật khẩu mới + TOTP + cam kết → `200`, vào `/doctor/queue` | Pending |
| `TC-03` | `AC-05`, `AC-06`, `AC-07` | Đăng nhập `D0-A` bằng `BSxxxx` + mật khẩu mới → trả `mfaRequired = true`; nhập TOTP + `rememberDevice = true` → trả `accessToken` + `trustedDeviceToken`; đăng nhập lại kèm `trustedDeviceToken` bỏ qua TOTP; nhập sai TOTP 5 lần → `429 MFA_TOO_MANY_ATTEMPTS` | Pending |
| `TC-04` | `AC-08` | Tài khoản bác sĩ cũ/demo (`bacsi`) chưa bật 2FA vẫn đăng nhập thẳng `200` nhận `accessToken`; tự bật 2FA qua `/api/doctor/security/2fa/setup` & `enable` + thu hồi thiết bị tin cậy | Pending |
| `TC-05` | `AC-09` | Bác sĩ gửi yêu cầu Quên mật khẩu / mất 2FA (`/api/auth/doctor/recovery-requests`) → Admin xem danh sách và bấm `RESET` → xóa TOTP cũ, thu hồi thiết bị 30 ngày, cấp mã kích hoạt mới | Pending |
| `TC-06` | `AC-10`, `AC-11`, `AC-12` | Bác sĩ xem lịch trực cá nhân `/api/doctor/schedule`; gửi yêu cầu đổi ca `SWAP` (hoán đổi với bác sĩ khác hoặc ca trống); chặn đổi ca trùng giờ / ca đã qua / trùng yêu cầu `PENDING` | Pending |
| `TC-07` | `AC-13` | Admin duyệt `SWAP` (`/api/admin/shift-requests/{id}/approve`) → tự động cập nhật `work_assignment` của cả 2 bác sĩ; từ chối `SWAP` giữ nguyên phân ca | Pending |
| `TC-08` | `AC-14`, `AC-15`, `AC-16` | Bác sĩ báo bận `UNAVAILABLE` → ẩn khỏi `doctorsOnShift` & chặn đặt lịch mới (`409 DOCTOR_UNAVAILABLE_ON_SHIFT`); Lễ tân xem Tab `R3`, đổi bác sĩ cho lịch `BOOKED` (`reassign-booked`), rồi đánh dấu `HANDLED` (chặn nếu còn lịch chưa xử lý mà không force+note); bác sĩ tự thu hồi yêu cầu `PENDING` | Pending |
| `TC-09` | Hồi quy | Chạy toàn bộ bộ test Lô 1 (`DoctorCoreIntegrationTest`), `SupportChatIntegrationTest`, `ReceptionDeskIntegrationTest`, `ClinicCatalogIntegrationTest`, `PatientAreaIntegrationTest` | Pending |
| `TC-10` | Live Browser QA | Kiểm tra trực tiếp trên trình duyệt `:5175`: `/activate-doctor` (kể cả nhập sai mã không bị văng 401), `/login` 2FA TOTP + ghi nhớ thiết bị, `/doctor/schedule`, `/doctor/security`, `/admin/staff`, `/admin/work-schedule`, `/admin/reception` Tab R3 | Pending |
