# TECHNICAL DESIGN: Đặt lịch khám từ trang chủ

BA spec: `docs/tasks/web-booking-ba-spec.md` (đã duyệt). Nền: `docs/design/admin-booking-tech-design.md` (đặt hộ).

- **Target Component/Layer:** Fullstack — backend module `booking` (+ một hàm mới ở `patient`), web feature `landing`,
  hai dòng nhãn kênh ở `features/admin/booking/api.ts`.

## 1. Quyết định chính

| Vấn đề | Quyết định | Lý do |
|---|---|---|
| Endpoint | Hai endpoint như `DoctorRequestController`: `POST /api/public/bookings` (khách, permitAll qua `/api/public/**`) và `POST /api/bookings` (`hasRole('PATIENT')`) | Pattern sẵn; họ tên/SĐT bệnh nhân lấy từ tài khoản, không tin client (AC-06) |
| Dùng chung logic với đặt hộ | Tách phần "kiểm ngày/buổi/bác sĩ + giữ khóa SĐT + đếm lịch chờ + lưu + bắt trùng slot" trong `createByStaff` thành hàm private `place(...)`; đặt hộ và đặt web đều gọi | Một chỗ cho quy tắc nghiệp vụ; hồi quy đặt hộ giữ nguyên |
| Giờ khi chọn bác sĩ (AC-12/13/15) | `lockOrCreateClinicShift` (khóa dòng ca khám — `SELECT … FOR UPDATE`) → `grid(shift)` trừ `takenTimes` trừ giờ đã qua → lấy giờ đầu; rỗng hoặc đủ `maxPatients` → 409 `DOCTOR_FULL` | Khóa ca khám tuần tự hóa các request cùng bác sĩ/buổi nên request sau thấy giờ request trước vừa lấy; unique index `uq_appointment_doctor_slot` vẫn là chốt cuối (`SLOT_TAKEN`) |
| Kênh | Enum thêm `WEB`; khách → `GUEST`, bệnh nhân (cho mình / người khác) → `WEB` | User chọn ở GATE 1 (GĐ-01) |
| Hồ sơ người khám | Khách / người khác: `PatientService.findOrCreateGuest(name, phone)` — như `findOrCreateAtReception` nhưng tạo mới với `source = GUEST`, owner NULL. Cho mình: `PatientService.findOrCreateSelf(userId, name, phone)` — hồ sơ `relation = SELF` của tài khoản, chưa có thì tạo (`source = APP`) | Không gọi chéo repository `patient`; `uq_patient_owner_self` đảm bảo một hồ sơ SELF |
| Giới hạn tần suất (AC-04, GĐ-04) | `BookingRateLimiter` (`@Component`, booking/service): `ConcurrentHashMap<String, ArrayDeque<Instant>>`, cửa sổ trượt 10 lần / 10 phút; khóa `ip:<remoteAddr>` (khách) hoặc `user:<id>`; dọn key rỗng khi map > 10 000. Vượt → 429 `RATE_LIMITED` | Không thêm thư viện; chấp nhận mất đếm khi restart. `remoteAddr` không đọc `X-Forwarded-For` (không tin header client; sau reverse proxy cần cấu hình `server.forward-headers-strategy` — ghi rủi ro) |
| Response | Record gọn `WebBookingResponse` thay vì `AppointmentRow` | Endpoint public không trả `patientId/patientCode`, tên nhân viên… |

## 2. Database Schema Changes — `V21__appointment_web_channel_symptoms.sql`

(Số version: cao nhất trên `origin/main` là V20; kiểm lại ngay trước commit.)

```sql
ALTER TABLE appointment DROP CONSTRAINT IF EXISTS ck_appointment_channel;
ALTER TABLE appointment ADD CONSTRAINT ck_appointment_channel
    CHECK (channel IN ('APP', 'GUEST', 'AI', 'WALK_IN', 'STAFF', 'WEB'));
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS symptoms VARCHAR(500);
```

Cột nullable, không backfill. Entity `Appointment`: `Channel` thêm `WEB`, field `symptoms`. Không index mới (đếm lịch
chờ đã có `idx_appointment_booker`).

## 3. Processing Flow

```
BookingWidget.send
  ├─ khách:            POST /api/public/bookings  {date, workShiftId, specialtyId?, doctorUserId?, fullName, phone, symptoms?}
  └─ bệnh nhân:        POST /api/bookings         {date, workShiftId, specialtyId?, doctorUserId?, symptoms?, other?: {fullName, phone}}
WebBookingController
  → rateLimiter.check("ip:"+remoteAddr | "user:"+me.id)                  // 429 RATE_LIMITED
  → AppointmentService.createByGuest(req) | createByPatient(me.id, req)
       patient: auth.get(userId) → phone trống → 400 PHONE_REQUIRED (AC-08)
       place(date, workShiftId, specialtyId, doctorUserId, startTime=null /*tự xếp*/, phone, patientResolver,
             channel, createdByUserId=null, symptoms)
         ├─ có bác sĩ: context() → lockOrCreateClinicShift → giờ trống sớm nhất | DOCTOR_FULL
         └─ không:    checkDateAndShift, SHIFT_ENDED, SPECIALTY_INVALID
         → lockPhone(phone) → đếm BOOKED ≥ max → 409 TOO_MANY_PENDING
         → patientResolver (findOrCreateGuest | findOrCreateSelf) — sau lockPhone để không tạo trùng hồ sơ
         → saveAndFlush; trùng uq_appointment_doctor_slot → 409 SLOT_TAKEN
  ← 201 WebBookingResponse
```

`createByStaff` giữ API cũ, gọi `place` với `startTime` bắt buộc khi có bác sĩ (`SLOT_REQUIRED`), `channel = STAFF`,
`symptoms = null`. Trong `place`: `startTime == null && doctor != null` ⇒ tự xếp; khác null ⇒ kiểm như hiện nay.

AuthService nằm module `auth`: dùng `auth.get(userId)` như `DoctorRequestService` (đã có tiền lệ).

## 4. API Contract Overview

`WebBookingResponse(String bookingCode, LocalDate visitDate, String workShiftName, String workShiftStart,
String workShiftEnd, OffsetDateTime startAt /*null nếu chưa xếp*/, String doctorName, String specialtyName,
String patientName, String phone)` — dựng từ `findRow(id)` sẵn có.

DTO request (record, Bean Validation, message tiếng Việt như `StaffBookingRequest`):

- `GuestBookingRequest`: `@NotNull date`, `@NotNull workShiftId`, `specialtyId`, `doctorUserId`,
  `@NotBlank @Size(max=120) fullName`, `@NotBlank @Pattern(^0\d{9}$) phone`, `@Size(max=500) symptoms`.
- `PatientBookingRequest`: `date`, `workShiftId`, `specialtyId`, `doctorUserId`, `symptoms`, `@Valid BookingFor other`
  (null = cho mình); `BookingFor(@NotBlank fullName, @Pattern phone)`.

Mã lỗi mới: `RATE_LIMITED` (429), `DOCTOR_FULL` (409), `PHONE_REQUIRED` (400, đã dùng ở doctor-request). Tái dùng:
`DATE_OUT_OF_RANGE`, `SHIFT_INVALID`/`activeShift`, `SHIFT_ENDED`, `NOT_ON_SHIFT`, `SPECIALTY_INVALID`,
`TOO_MANY_PENDING`, `SLOT_TAKEN`, `VALIDATION_ERROR`.

Danh sách nhân viên: `AppointmentRow` thêm `symptoms` (cuối record), `ROW_SELECT` thêm `a.symptoms AS "symptoms"`,
view thêm `getSymptoms()`. FE trang danh sách chưa dùng (GĐ-07).

## 5. Frontend

- `features/landing/api.ts`: `bookingApi.createGuest(body)`, `bookingApi.createForPatient(body)` + type
  `WebBookingResult`.
- `BookingWidget`: prop mới `asPatient?: boolean` (widget lồng "Đặt cho người khác" truyền `asPatient`), `send` gọi API
  thật: `booker` → `createForPatient` không `other`; `asPatient` → `createForPatient` với `other`; còn lại `createGuest`.
  Thành công → `done` hiện mã lịch, giờ khám đã xếp (nếu có). Lỗi → `message.error(errorMessage(e))`, form giữ dữ liệu;
  `fieldErrors` gắn vào ô tương ứng; mã `FORBIDDEN` → thông báo dùng "Đặt lịch hộ" (AC-10). Trong `modal.confirm`
  `onOk` bắt lỗi và đóng hộp (không để promise reject treo modal). Nút đã `loading` → AC-20.
- `features/admin/booking/api.ts`: `AppointmentChannel` thêm `'WEB'`; `CHANNEL_LABEL`: `GUEST: 'Web – khách'`,
  `WEB: 'Web – tài khoản'`. Chỉ sửa hai dòng này; báo session đang sửa trang Lịch hẹn qua shared notes.

## 6. Permission Model

| Endpoint | Ai | Kiểm |
|---|---|---|
| `POST /api/public/bookings` | Ai cũng gọi được | permitAll (`/api/public/**`); rate limit theo IP; giới hạn lịch chờ theo SĐT |
| `POST /api/bookings` | Bệnh nhân | `@PreAuthorize("hasRole('PATIENT')")`; nhân viên → 403; danh tính từ JWT |
| `GET /api/reception/appointments` | ADMIN, RECEPTIONIST | Không đổi; thêm field `symptoms` |

Khách không chọn được hồ sơ có sẵn (không gửi `patientId`), nên không gắn lịch vào hồ sơ người khác ngoài quy tắc tên +
SĐT trùng khớp (GĐ chấp nhận như lễ tân).

## 7. Risks & Edge Cases

| Rủi ro | Xử lý |
|---|---|
| Hai request cùng bác sĩ/buổi (AC-15) | Khóa dòng ca khám trong `lockOrCreateClinicShift`; unique index là chốt cuối → `SLOT_TAKEN` |
| Hai request cùng SĐT vượt giới hạn | `lockPhone` (advisory lock) trước khi đếm — giữ như đặt hộ |
| Thứ tự khóa (ca khám rồi SĐT) | Giống `createByStaff` hiện tại → không đảo thứ tự, tránh deadlock |
| Spam đổi SĐT liên tục | Rate limit theo IP; bộ nhớ, đếm lại khi restart (GĐ-04) |
| Sau reverse proxy mọi khách chung IP | Ghi chú triển khai: bật `server.forward-headers-strategy=native` khi có proxy tin cậy; ngoài phạm vi task |
| Trường hợp không có ca khám đã sinh khi chọn bác sĩ | `lockOrCreateClinicShift` sinh lười như đặt hộ |
| Ca làm việc ngắn hơn slot | `SHIFT_TOO_SHORT` sẵn có |
| FE nhân viên mở trang chủ | `booker` chỉ có với PATIENT (`HomePage`); nhân viên bị chuyển trang; endpoint vẫn 403 nếu gọi thẳng |
| `AppointmentRow` đổi shape | Chỉ thêm field cuối; FE admin bỏ qua field thừa |

## 8. Test (gợi ý cho QA)

Service integration test (DB `qa_*`) theo mẫu test đặt hộ hiện có: khách không chỉ định / chỉ định (giờ sớm nhất, bỏ giờ
đã qua, kín lịch), bệnh nhân cho mình (có / chưa có hồ sơ SELF, thiếu SĐT), cho người khác (đếm giới hạn theo SĐT người
khám), triệu chứng lưu và trả ở danh sách, kênh đúng; controller: 403 nhân viên, 429 rate limit, 400 validation; hồi quy
`createByStaff`. FE: `npm run typecheck`.
