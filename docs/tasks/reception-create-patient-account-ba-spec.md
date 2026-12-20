# BA SPEC (Flow C): Lễ tân tạo tài khoản bệnh nhân bằng SĐT

- **Trạng thái:** Đã triển khai & hoàn tất kiểm thử QA
- **Domain:** `auth`, `patient`, `booking` (controller `/api/reception`), `admin/reception`
- **Migration DB:** Không cần (dùng lại cột `patient.owner_user_id` và bảng `users` sẵn có)

## 1. Bối cảnh & Mục tiêu

Bệnh nhân đến khám trực tiếp tại quầy hoặc được lễ tân tạo hồ sơ có `patient.owner_user_id = NULL` nên chưa thể đăng nhập vào hệ thống để xem lịch hẹn / hồ sơ. Task này cho phép **Lễ tân (`RECEPTIONIST`)** hoặc **Quản trị (`ADMIN`)** cấp nhanh tài khoản `PATIENT` cho bệnh nhân ngay tại quầy bằng **số điện thoại (SĐT)** với **mật khẩu ngẫu nhiên 6 ký tự**.

## 2. User Story

- **US-01:** Là **Lễ tân**, tôi muốn bấm nút **Tạo TK** ngay trên dòng bệnh nhân (hoặc trong hộp thoại **Hồ sơ bệnh nhân** ở tab Tiếp đón hôm nay) để cấp tài khoản đăng nhập bằng SĐT cho bệnh nhân chưa có tài khoản.
- **US-02:** Là **Lễ tân**, khi tạo hồ sơ bệnh nhân mới tại `/admin/reception-patients`, tôi muốn có nút **Tạo hồ sơ & Tài khoản** để hoàn tất cả hai việc trong một lần thao tác.
- **US-03:** Là **Lễ tân**, sau khi tạo tài khoản, tôi muốn thấy SĐT đăng nhập + mật khẩu tạm 6 ký tự và có nút **Sao chép thông tin** để gửi/đọc cho bệnh nhân.
- **US-04:** Là **Bệnh nhân**, tôi có thể đăng nhập bằng SĐT và mật khẩu tạm 6 ký tự vừa được cấp để truy cập tài khoản của mình.

## 3. Tiêu chí nghiệm thu (Acceptance Criteria)

- **AC-01 (Quyền truy cập):** Chỉ `ADMIN` và `RECEPTIONIST` được gọi `POST /api/reception/patients/{id}/account`. Chưa đăng nhập → `401`. Role khác (`PATIENT`, `DOCTOR`, ...) → `403`.
- **AC-02 (Tạo tài khoản bằng SĐT & mật khẩu 6 ký tự):**
  - Tài khoản tạo ra có vai trò `PATIENT`, `phone` lấy từ hồ sơ bệnh nhân.
  - Email nội bộ tự sinh dạng `<sdt>@patient.medischedule.local` để thỏa ràng buộc `users.email NOT NULL UNIQUE` (thêm hậu tố timestamp nếu trùng).
  - Mật khẩu tạm sinh bằng `SecureRandom`, dài đúng **6 ký tự**, loại bỏ ký tự dễ nhầm (`0/O`, `1/l/I`).
  - Mật khẩu tạm chỉ trả về **một lần** trong response, không lưu plaintext trong DB.
- **AC-03 (Không tạo hồ sơ trùng lặp):**
  - Quá trình tạo tài khoản **không phát `UserCreatedEvent`**, tránh `PatientService.onUserCreated` tự tạo thêm hồ sơ `Patient` thứ hai.
  - Sau khi tạo, hồ sơ gốc được gán `owner_user_id = user.id`.
- **AC-04 (Chặn trường hợp lỗi):**
  - Hồ sơ không tồn tại hoặc đã bị gộp (`merged_into IS NOT NULL`) → `404 PATIENT_NOT_FOUND`.
  - Hồ sơ đã có `owner_user_id` → `409 PATIENT_ALREADY_HAS_ACCOUNT`.
  - Hồ sơ không có SĐT → `400 PHONE_REQUIRED`.
  - SĐT đã thuộc tài khoản `users` khác → `409 PHONE_EXISTS`.
- **AC-05 (Hiển thị trạng thái & UI):**
  - `PatientLite` trả thêm `ownerUserId` và `accountEmail` trên `GET /api/reception/patients/search` và `GET /api/reception/patients/{id}`.
  - Trang `/admin/reception-patients` có cột **Tài khoản** (`Đã có TK` / `Chưa có TK`), nút **Tạo TK** trên từng dòng chưa có tài khoản, và nút **Tạo hồ sơ & Tài khoản** trong modal tạo hồ sơ mới.
  - Hộp thoại `PatientQuickModal` (dùng ở cả **Tiếp đón hôm nay** lẫn **Hồ sơ bệnh nhân**) hiển thị trạng thái tài khoản và nút **Tạo tài khoản**.
  - Modal `PatientAccountCredentialsModal` hiển thị SĐT đăng nhập, mật khẩu 6 ký tự và nút **Sao chép thông tin**.

## 4. Hợp đồng API (API Contract)

### `POST /api/reception/patients/{id}/account`
- **Auth:** `ADMIN` hoặc `RECEPTIONIST`
- **Request body:** Không cần
- **Response `201 Created`:**
```json
{
  "patientId": 12,
  "patientCode": "BN000012",
  "userId": 99,
  "fullName": "Nguyễn Văn A",
  "phone": "0912345678",
  "temporaryPassword": "Ab3kZ9"
}
```
- **Mã lỗi:**
  - `401` — chưa đăng nhập
  - `403` — không có quyền `ADMIN` / `RECEPTIONIST`
  - `404 PATIENT_NOT_FOUND` — hồ sơ không tồn tại hoặc đã gộp
  - `409 PATIENT_ALREADY_HAS_ACCOUNT` — hồ sơ đã liên kết tài khoản
  - `400 PHONE_REQUIRED` — hồ sơ chưa có SĐT
  - `409 PHONE_EXISTS` — SĐT đã được tài khoản khác sử dụng

## 5. Các file đã thay đổi

- Backend:
  - `backend/src/main/java/vn/medischedule/auth/service/AuthService.java`
  - `backend/src/main/java/vn/medischedule/patient/dto/PatientDtos.java`
  - `backend/src/main/java/vn/medischedule/patient/service/PatientService.java`
  - `backend/src/main/java/vn/medischedule/booking/web/ReceptionAppointmentController.java`
  - `backend/src/test/java/vn/medischedule/patient/service/PatientServiceTest.java`
- Frontend:
  - `web/src/features/admin/booking/api.ts`
  - `web/src/features/admin/reception/api.ts`
  - `web/src/features/admin/reception/PatientAccountCredentialsModal.tsx`
  - `web/src/features/admin/reception/PatientQuickModal.tsx`
  - `web/src/features/admin/reception/ReceptionPatientsPage.tsx`

## 6. Kết quả kiểm thử QA

### Unit test & Kiểm kiểu
- Backend: `.\mvnw.cmd test "-Dtest=PatientServiceTest,ReceptionDeskServiceTest"` → **40/40 PASS** (`Failures: 0, Errors: 0, Skipped: 0`).
- Frontend: `npm --prefix D:\medischedule\web run typecheck` → **PASS** (`exit code 0`).

### Kiểm thử API, phân quyền & DB trực tiếp (`http://localhost:8085`, `medischedule-postgres-1`)
| # | Kịch bản / AC | Kết quả mong đợi | Kết quả thực tế | Trạng thái |
|---|---|---|---|---|
| 1 | Gọi `POST /api/reception/patients/1/account` chưa đăng nhập (AC-01) | `401` | `401` | PASS |
| 2 | Tạo hồ sơ bệnh nhân test (`0999888777`) bằng quyền `ADMIN` | `201 Created` | `201` (`id=30`, `BN000030`) | PASS |
| 3 | Cấp tài khoản bằng SĐT cho hồ sơ vừa tạo (AC-02) | `201 Created`, mật khẩu 6 ký tự | `201` (`userId=42`, `pwdLen=6`, `phone=0999888777`) | PASS |
| 4 | Gọi cấp tài khoản lần 2 cho cùng hồ sơ (AC-04) | `409 PATIENT_ALREADY_HAS_ACCOUNT` | `409 PATIENT_ALREADY_HAS_ACCOUNT` | PASS |
| 5 | `GET /api/reception/patients/30` trả trạng thái tài khoản (AC-05) | Có `ownerUserId` & `accountEmail` | `ownerUserId=42`, `accountEmail=0999888777@patient.medischedule.local` | PASS |
| 6 | Kiểm tra DB bảng `patient` với SĐT `0999888777` (AC-03) | `count = 1` (không trùng hồ sơ) | `1` | PASS |
| 7 | `POST /api/auth/login` bằng SĐT + mật khẩu 6 ký tự vừa cấp (US-04) | `200`, role `PATIENT` | `200`, `role=PATIENT`, `phone=0999888777` | PASS |
| 8 | Tài khoản `PATIENT` gọi `POST /api/reception/patients/30/account` (AC-01) | `403` | `403` | PASS |
| 9 | Gọi cấp tài khoản cho hồ sơ không tồn tại `99999999` (AC-04) | `404 PATIENT_NOT_FOUND` | `404 PATIENT_NOT_FOUND` | PASS |
| 10 | Dọn dữ liệu test (`patient` id=30, `users` id=42) | `count = 0` | `DELETE 1` / `DELETE 1` / `count=0` | PASS |
