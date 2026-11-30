# TECHNICAL DESIGN: Khu bệnh nhân — Lịch hẹn của tôi, Lịch sử khám, Hồ sơ khám bệnh

- **BA spec:** `docs/tasks/patient-history-ba-spec.md` (Đã phê duyệt 30/11/2026) · **Mockup:** https://claude.ai/artifact/YBcGH6jfQ5L7TVNmTU3jpC
- **Target Component/Layer:** Fullstack — backend `booking`, `emr`, `pharmacy`, `patient`, `storage`; web `features/patient` (mới), `app/`, `features/home`, `features/auth`, `features/landing`.

## 0. Quyết định chính (core → tradeoff → decision)

| # | Vấn đề | Đánh đổi | Quyết định |
|---|---|---|---|
| D1 | Nhận biết lịch "tài khoản đã đặt cho người khác" (AC-04b, AC-14) | Suy theo SĐT người đặt: sai khi SĐT dùng chung, lộ lịch người khác. Thêm cột: cần migration nhưng chính xác | Cột mới `appointment.booked_by_user_id` (tài khoản bệnh nhân đặt trên web). Ghi cho **mọi** lịch `createByPatient` (cả cho mình lẫn người khác) — đơn giản, không rẽ nhánh |
| D2 | Ngày hủy (AC-11) — bảng chưa có cột | Lấy từ audit_log (chưa chạy) / bỏ ngày hủy | Cột mới `appointment.cancelled_at`; set ở cả hủy của lễ tân và bệnh nhân. Lịch hủy cũ = NULL → UI không hiện ngày |
| D3 | Danh sách lịch cần biết "có bệnh án đã ký" (AC-10) mà `booking` không được phụ thuộc `emr` (emr sẽ gọi booking → vòng phụ thuộc) | Gọi EmrService: tạo vòng bean. Join SQL chỉ đọc: theo đúng ngoại lệ đã ghi trong `AppointmentRepository` ("read-model chỉ ĐỌC, join bảng module khác") | Read-model native query trong `AppointmentRepository` có cột `has_record` = EXISTS medical_record đã ký. Chiều phụ thuộc service: `emr → booking`, `emr → patient`, `emr → pharmacy`, `emr → storage`; `booking` không gọi `emr` |
| D4 | Lọc hồ sơ / chia tab ở server hay client | Server: thêm tham số, phân trang. Client: một request, đủ nhanh vì ít dòng (GĐ-13) | Một endpoint trả toàn bộ lịch trong phạm vi (sắp tới: tất cả; đã qua/đã hủy: 24 tháng), web lọc hồ sơ + chia tab. Server tính sẵn `cancellable` / `cancelDeadline` để UI không tự tính giờ |
| D5 | File kết quả xét nghiệm (AC-31) | Presigned URL MinIO: ai có link đều mở được trong thời hạn, cần cấu hình host MinIO public. Stream qua backend sau khi kiểm quyền: mỗi lần xem đi qua JWT | Endpoint stream bytes sau khi kiểm sở hữu, `Cache-Control: private, no-store`. Web tải bằng `http` (JWT) dạng blob → `URL.createObjectURL` → mở tab mới, thu hồi URL sau 60 giây |
| D6 | Đơn thuốc ở module `pharmacy` (mới có entity) | emr đọc thẳng repository pharmacy: vi phạm boundary | Thêm `PrescriptionRepository` + `PrescriptionService.forAppointment(appointmentId)` trong `pharmacy`, trả DTO; emr gọi service |
| D7 | Tên dịch vụ cận lâm sàng ở bảng `service` (module billing, chưa có service) | Tạo service billing chỉ để lấy tên | Read-model native query của `LabOrderRepository` (emr) join `service` lấy tên — cùng ngoại lệ chỉ-đọc như D3 |
| D8 | Dữ liệu mẫu (AC-38) | Repeatable `db/seed/R__seed_dev_data.sql` chỉ nạp khi bật `classpath:db/seed`; quy ước team (memory): dữ liệu mẫu là migration mới, idempotent | Migration riêng `V24__patient_history_mock.sql`, idempotent (`WHERE NOT EXISTS` theo khóa tự nhiên: email tài khoản mẫu, `booking_code`) |

## 1. Database Schema Changes

Số version: `origin/main` cao nhất là V22 (đã `git fetch` 30/11/2026). Dev `git fetch` lại trước khi tạo file.

**`V23__appointment_booked_by_and_cancelled_at.sql`**

- `ALTER TABLE appointment ADD COLUMN booked_by_user_id BIGINT REFERENCES users (id);` — NULL với lịch cũ, khách, lễ tân, vãng lai.
- `ALTER TABLE appointment ADD COLUMN cancelled_at TIMESTAMPTZ;`
- `CREATE INDEX idx_appointment_booked_by ON appointment (booked_by_user_id) WHERE booked_by_user_id IS NOT NULL;`
- Đã có sẵn, không thêm: `idx_appointment_patient (patient_id)`, `idx_patient_owner (owner_user_id)`, `idx_lab_order_appointment`, `prescription.appointment_id UNIQUE`, `medical_record` khóa chính = `appointment_id`.
- Entity `Appointment`: thêm `bookedByUserId`, `cancelledAt` (Javadoc tiếng Việt như các field khác).

**`V24__patient_history_mock.sql`** (AC-38) — tài khoản bệnh nhân mẫu (role PATIENT, email cố định, mật khẩu bcrypt lấy theo cách V9 tạo tài khoản mẫu), hồ sơ SELF + 1 hồ sơ CHILD; lịch: 3 lượt DONE có `medical_record.signed_at` (một có 2 lab_order DONE kèm `result_values` có chỉ số vượt khoảng + 1 lab_order có `result_file_key`; một có đơn DISPENSED với 1 dòng thay thế APPROVED; một không xét nghiệm, đơn SIGNED), 1 DONE bệnh án chưa ký, 1 NO_SHOW, 1 CANCELLED (có `cancel_reason`, `cancelled_at`), 2 BOOKED tương lai tính theo `CURRENT_DATE` (một chưa xếp bác sĩ, một có `booked_by_user_id` cho người ngoài tài khoản). Thuốc/dịch vụ mẫu chèn nếu chưa có (theo tên). File kết quả mẫu: key trỏ object không tồn tại được chấp nhận — endpoint trả 404 `FILE_NOT_FOUND`, ghi rõ trong comment.

## 2. Processing Flow / Sequence

### 2.1 Danh sách lịch hẹn (AC-04 → AC-13)

`GET /api/patient/appointments` → `PatientAppointmentController` (booking) → `AppointmentService.myAppointments(userId)`:

1. `AppointmentRepository.findMyRows(userId, since = today − 24 tháng)` — native read-model:
   `FROM appointment a JOIN patient p ON p.id = a.patient_id LEFT JOIN work_shift / shift / staff+users / specialty / room`
   `WHERE (p.owner_user_id = :userId OR a.booked_by_user_id = :userId) AND (a.status IN ('BOOKED','CHECKED_IN','IN_PROGRESS') OR a.visit_date >= :since)`;
   cột thêm: `p.relation`, `owned = (p.owner_user_id = :userId)`, `has_record = EXISTS (SELECT 1 FROM medical_record mr WHERE mr.appointment_id = a.id AND mr.signed_at IS NOT NULL)`, `designation_fee`, `cancelled_at`, `checked_in_at`, `queue_number`, `channel`, `created_at`.
2. Service tính cho từng dòng: `cancellable` (status BOOKED và now ≤ deadline), `cancelDeadline` = mốc − `booking.cancel_before_hours` (đọc qua `SystemSettingService.intValue` như `MAX_PENDING_KEY`, mặc định 2). Mốc = `start_at` nếu có, ngược lại `visit_date` + giờ bắt đầu buổi (`work_shift.start_time` đã có trong row) theo `CLINIC_ZONE` (GĐ-04). `hasRecord` chỉ trả true khi `owned` (AC-10: người đặt hộ ngoài tài khoản không xem bệnh án).
3. Trả `MyAppointments { people: [...], items: [...] }`. `people` = hồ sơ của tài khoản (`PatientService.byOwner`, SELF trước) + người ngoài tài khoản có trong items (relation `BOOKED_FOR`), để bộ chọn có cả người chưa có lịch.
4. Web: `useQuery(['patient','appointments'])`; lọc theo `patientId` đang chọn; tab theo status (Sắp tới: BOOKED/CHECKED_IN/IN_PROGRESS sắp tăng dần theo `visitDate`, giờ; Đã qua: DONE/NO_SHOW giảm dần; Đã hủy: CANCELLED giảm dần). Thẻ đầu tab Sắp tới làm nổi bật.

### 2.2 Hủy lịch (AC-15 → AC-20)

`POST /api/patient/appointments/{id}/cancel {reason}` → `AppointmentService.cancelByPatient(userId, id, req)` (`@Transactional`):

1. `lockById(id)` (khóa dòng như `cancel` hiện có). Không thấy → 404 `APPOINTMENT_NOT_FOUND`.
2. Phạm vi: `a.bookedByUserId == userId` hoặc `patients.isOwnedBy(a.patientId, userId)` (method mới ở `PatientService`). Sai → **404** cùng mã (AC-18, không lộ tồn tại).
3. `status != BOOKED` → 409 `NOT_CANCELLABLE` "Lịch đã thay đổi trạng thái, vui lòng tải lại" (AC-17, AC-20).
4. now > deadline (cùng công thức 2.1) → 409 `CANCEL_TOO_LATE` "Chỉ hủy được trước giờ hẹn N giờ. Vui lòng gọi phòng khám." (AC-16).
5. Set `CANCELLED`, `cancelReason`, `cancelledAt = now(clock)`, flush. Ô giờ tự trống vì mọi truy vấn giờ đã loại CANCELLED; số lịch chờ theo SĐT tự giảm vì đếm theo status BOOKED (AC-15) — không cần code thêm.
6. Trả dòng `MyAppointment` mới. Web invalidate `['patient','appointments']`.

`cancel` của lễ tân giữ nguyên hành vi (vẫn cho CHECKED_IN, không áp hạn giờ) — chỉ thêm `setCancelledAt`. Không tách hàm chung để tránh đổi hành vi lễ tân.

### 2.3 Đặt lịch web ghi tài khoản người đặt (AC-14)

`AppointmentService.createByPatient`: thêm `userId` vào `Draft` (field mới `bookedByUserId`), `place()` gọi `a.setBookedByUserId(d.bookedByUserId())`. `createByGuest`, `createByStaff`, `walkIn`, `createFromDoctorRequest` truyền `null`.

### 2.4 Lịch sử khám (AC-21 → AC-26)

`GET /api/patient/records?patientId={id}` → `PatientRecordController` (emr) → `EmrService.history(userId, patientId)` (readOnly):

1. `patientId` rỗng → hồ sơ SELF của tài khoản; không có SELF → hồ sơ đầu tiên; tài khoản chưa có hồ sơ nào → trả `profile = null`, `visits = []`.
2. `PatientService.requireOwned(patientId, userId)` → `PatientProfile`; không thuộc → 404 `PATIENT_NOT_FOUND`.
3. `MedicalRecordRepository.findHistoryRows(patientId)` — native read-model: `medical_record mr JOIN appointment a ON a.id = mr.appointment_id` `WHERE a.patient_id = :patientId AND a.status = 'DONE' AND mr.signed_at IS NOT NULL`, join work_shift / staff+users / specialty, cột đếm con: `lab_count` (lab_order status <> 'CANCELLED'), `rx_item_count` + `rx_status` (prescription status <> 'DRAFT'); sắp `visit_date DESC`.
4. Trả `PatientHistory { profile, visitCount, lastVisitDate, visits[] }`; `bhytExpired = bhytValidTo < today`. Web nhóm theo năm, lọc chuyên khoa/năm client-side; option lọc dựng từ `visits` (AC-23).
5. Bộ chọn hồ sơ dùng `GET /api/patient/profiles` → `PatientService.byOwner(userId)` (đã có).

### 2.5 Hồ sơ một lượt khám (AC-27 → AC-36)

`GET /api/patient/records/{appointmentId}` → `EmrService.detail(userId, appointmentId)`:

1. `MedicalRecordRepository.findById(appointmentId)` có `signedAt != null`; không → 404 `RECORD_NOT_FOUND` "Không tìm thấy hồ sơ khám".
2. `AppointmentService.rowForRecord(appointmentId)` (public mới, trả `AppointmentRow` có sẵn) → `PatientService.requireOwned(row.patientId, userId)`; sai → cùng 404 (AC-35).
3. `vitalSigns` JSON → record `VitalSigns(bp, pulse, temp, spo2, weight)` (Jackson, field thiếu = null; JSON hỏng → coi như rỗng, log warn).
4. `LabOrderRepository.findForAppointment(appointmentId)` (read-model join `service.name`, loại CANCELLED). `resultValues` JSON → `LabValue(code, value, unit, refLow, refHigh, flag)`; `flag` tính server: value số và có ref → `HIGH`/`LOW`/`NORMAL`, còn lại null (AC-29). Status ORDERED → UI "Chờ kết quả" (AC-30). Trả `hasFile` thay vì key.
5. `PrescriptionService.forAppointment(appointmentId)` → `Optional<PrescriptionView>`; DRAFT → empty (AC-33). Mỗi dòng: `substituteStatus == APPROVED` → dùng `substituteDrug` + `substituted = true`, ngược lại thuốc gốc (AC-32). "Dạng bào chế" lấy từ `drug.unit` (bảng `drug` không có cột dạng bào chế), hiện kèm `activeIngredient`.
6. Tái khám (AC-34): `followUpDate` != null → `AppointmentService.bookedCodeOn(patientId, followUpDate)` (public mới, trả `Optional<String>` booking code của lịch BOOKED cùng hồ sơ cùng ngày). `canBookFollowUp = code rỗng && followUpDate >= today`.
7. Trả `RecordDetail { signedAt, appointment(info), patient(PatientProfile rút gọn), vitals, symptoms, icd10Code, diagnosis, labOrders[], prescription?, advice, followUp{date, bookingCode, canBook} }`.

`GET /api/patient/records/{appointmentId}/lab-orders/{labOrderId}/file` → bước 1–2 như trên, lab order phải thuộc `appointmentId` và có `resultFileKey` (không → 404 `FILE_NOT_FOUND`) → `StorageService.read(key)` → bytes + content-type, `Cache-Control: private, no-store`, `Content-Disposition: inline`.

### 2.6 Web

- `features/patient/` (mới): `index.ts` (export default `PatientRoutes`), `PatientRoutes.tsx`, `api.ts` (+ type), `layout/PatientLayout.tsx` (header như mockup: logo, "Lịch hẹn", "Lịch sử khám", `UserMenu`-giống; kiểm `me.role === 'PATIENT'`, khác thì `<Navigate to="/" replace />` — theo pattern `AdminLayout`), `pages/MyAppointmentsPage.tsx`, `pages/HistoryPage.tsx`, `pages/RecordPage.tsx`, `components/AppointmentCard.tsx`, `components/CancelDialog.tsx`, `patient.css` (chỉ `var(--ms-*)`, không box-shadow).
- Route (`app/router.tsx`): `const PatientRoutes = lazy(() => import('@/features/patient'))`; `<Route path="/me/*" element={<RequireAuth><PatientRoutes /></RequireAuth>} />`. Bên trong: `appointments` (mặc định, `index` → redirect), `history`, `records/:appointmentId`.
- AC-02: `RequireAuth` truyền `state={{ from: location.pathname + location.search }}`; `LoginPage` sau đăng nhập: có `from` bắt đầu bằng `/me/` và role PATIENT → về `from`, ngược lại giữ logic hiện tại. Chỉ nhận đường dẫn nội bộ (bắt đầu `/`, không `//`) — chống open redirect.
- AC-01: `features/home/UserMenu.tsx` thêm 2 mục "Lịch hẹn của tôi" (`/me/appointments`), "Lịch sử khám" (`/me/history`) khi `me.role === 'PATIENT'`. Layout bệnh nhân dùng lại `UserMenu` qua `@/features/home` (export thêm ở `index.ts`).
- AC-12/AC-13/AC-34: nút "Đặt lịch mới"/"Đặt lịch khám"/"Đặt lịch tái khám" → `navigate('/#dat-lich')`; `LandingLayout` thêm effect cuộn tới `location.hash` khi mount (đã có `scrollToId`). Lịch mới tự hiện vì React Query refetch khi mount trang Lịch hẹn (không cần landing biết key của patient).
- Hủy: `CancelDialog` dùng `Modal` + `Radio` 4 lý do + `Input.TextArea` (maxLength 200) khi chọn "Khác"; lỗi `CANCEL_TOO_LATE` / `NOT_CANCELLABLE` → `message.error(errorMessage(e))` rồi invalidate.
- File kết quả: `patientApi.labFile(apptId, labId)` = `http.get(..., { responseType: 'blob' })`.
- Ẩn theo GĐ-06/07/09: không nút Đổi lịch, Tải PDF, In, Cập nhật hồ sơ.
- AC-37: bố cục flex-wrap như mockup, bảng trong `overflow-x: auto`, `Button` size large (≥ 44px).

## 3. API Contract Overview

Tất cả cần JWT; controller gắn `@PreAuthorize("hasRole('PATIENT')")` (AC-03). Người dùng lấy từ `@AuthenticationPrincipal AuthUser me`, không nhận userId từ client. Lỗi theo `{code, message, fields}`.

| Method | Path | Module / Controller | Body / Query | Trả về | Lỗi |
|---|---|---|---|---|---|
| GET | `/api/patient/appointments` | booking / `PatientAppointmentController` | — | `MyAppointments {people[], items[]}` | — |
| POST | `/api/patient/appointments/{id}/cancel` | booking / `PatientAppointmentController` | `PatientCancelRequest {reason: @NotBlank @Size(max=200)}` | `MyAppointment` | 400 validation, 404 `APPOINTMENT_NOT_FOUND`, 409 `NOT_CANCELLABLE`, 409 `CANCEL_TOO_LATE` |
| GET | `/api/patient/profiles` | patient / `PatientSelfController` (mới) | — | `PatientProfile[]` | — |
| GET | `/api/patient/records` | emr / `PatientRecordController` | `patientId?` | `PatientHistory` | 404 `PATIENT_NOT_FOUND` |
| GET | `/api/patient/records/{appointmentId}` | emr / `PatientRecordController` | — | `RecordDetail` | 404 `RECORD_NOT_FOUND` |
| GET | `/api/patient/records/{appointmentId}/lab-orders/{labOrderId}/file` | emr / `PatientRecordController` | — | bytes | 404 `RECORD_NOT_FOUND`, 404 `FILE_NOT_FOUND` |

`MyAppointment`: `id, bookingCode, visitDate, workShiftName, workShiftStart, workShiftEnd, startAt, status, channel, designated, designationFee, doctorName, specialtyName, roomName, queueNumber, checkedInAt, symptoms, cancelReason, cancelledAt, createdAt, patientId, patientName, relation (SELF|CHILD|PARENT|OTHER|BOOKED_FOR), hasRecord, cancellable, cancelDeadline`.
`MyAppointments.people[]`: `patientId, fullName, relation`.
`HistoryVisit`: `appointmentId, visitDate, workShiftName, doctorName, specialtyId, specialtyName, icd10Code, diagnosis, labCount, rxItemCount, rxStatus, followUpDate`.
Chi tiết field từng record do Dev định nghĩa trong `*Dtos.java` của module theo các danh sách trên; TL quyết có cần phase contract-detail.

## 4. Permission Model

| Ai | Được | Không được |
|---|---|---|
| PATIENT | Xem lịch của hồ sơ mình sở hữu (`patient.owner_user_id`) + lịch có `booked_by_user_id` = mình; hủy các lịch đó khi BOOKED và còn hạn; xem lịch sử / bệnh án đã ký / file kết quả của hồ sơ mình sở hữu | Xem bệnh án của người chỉ được đặt hộ (`BOOKED_FOR`); thấy lịch/bệnh án tài khoản khác (trả 404, không 403, để không dò được id) |
| ADMIN, RECEPTIONIST, DOCTOR, PHARMACIST | — | Gọi `/api/patient/**` (403 do `@PreAuthorize`) |
| Chưa đăng nhập | — | 401 → web về `/login` kèm `from` |

Mọi kiểm sở hữu nằm ở service (không tin `patientId` client gửi). Ownership của hồ sơ: một nguồn duy nhất `PatientService.isOwnedBy / requireOwned` (method mới).

## 5. Risks & Edge Cases

| Rủi ro / biên | Xử lý |
|---|---|
| Lễ tân check-in/hủy giữa lúc bệnh nhân bấm hủy (AC-20) | `lockById` (PESSIMISTIC_WRITE) rồi mới kiểm status → 409 `NOT_CANCELLABLE`; web tải lại danh sách |
| Hủy sát giờ (AC-16) | Deadline tính ở server bằng field `clock` của service (test thay được); web chỉ hiển thị `cancellable`/`cancelDeadline`, nhưng server vẫn chặn khi đồng hồ client lệch |
| Lịch chưa xếp giờ (AC-08, GĐ-04) | Mốc hạn hủy = giờ bắt đầu buổi; `work_shift.start_time` đã có trong row |
| Lịch đặt cho người khác trước V23 (GĐ-02) | `booked_by_user_id` NULL → không hiện; chấp nhận, không bù dữ liệu |
| Một người vừa là hồ sơ của tài khoản vừa được đặt hộ | `owned` ưu tiên: relation lấy theo hồ sơ, có `hasRecord` |
| Hồ sơ đã gộp (GĐ-11) | Luồng gộp hồ sơ chưa có code (không chỗ nào ghi `merged_into`); task này lọc `people` theo `merged_into IS NULL`, lịch của hồ sơ đã gộp vẫn hiện theo tên hồ sơ gốc. Ghi lại để xử lý khi làm luồng gộp |
| JSON `vital_signs` / `result_values` hỏng | Parse lỗi → bỏ qua mục đó, log warn, không 500 |
| `result_values.value` không phải số | `flag = null` |
| N+1 | Danh sách lịch và lịch sử: mỗi trang một native query; chi tiết: 4–5 query cố định (record, row, lab orders, prescription + items fetch join drug/substituteDrug, follow-up) |
| Tài khoản bệnh nhân chưa có SĐT/hồ sơ SELF | `people` rỗng → trang hiện trạng thái trống (AC-12, AC-25) |
| Mở file không cache | `Cache-Control: private, no-store`; blob URL thu hồi sau 60 giây |
| Open redirect qua `from` | Chỉ nhận đường dẫn bắt đầu `/me/` |
| Hồi quy (spec §4) | Test đặt lịch web (3 kênh), hủy lễ tân (vẫn cho CHECKED_IN, nay có `cancelled_at`), danh sách `/admin/bookings`, hàng đợi |

## 6. File dự kiến (ước lượng cho TL)

Backend: migration V23, V24; `Appointment` (2 field); `AppointmentRepository` (`findMyRows`, `findBookedCodeOn`); `AppointmentService` (`myAppointments`, `cancelByPatient`, `rowForRecord`, `bookedCodeOn`, `Draft` + `place` + `cancel`); `AppointmentDtos` (record mới); `PatientAppointmentController` (mới); `PatientService` (`isOwnedBy`, `requireOwned`); `PatientSelfController` (mới); emr: `MedicalRecordRepository`, `LabOrderRepository`, `EmrService`, `EmrDtos`, `PatientRecordController` (mới); pharmacy: `PrescriptionRepository`, `PrescriptionService`, `PharmacyDtos` (mới); test service + controller (`@WebMvcTest`) cho cancel/ownership.
Web: `features/patient/*` (~9 file), `app/router.tsx`, `app/guards.tsx`, `features/auth/pages/LoginPage.tsx`, `features/home/UserMenu.tsx` + `index.ts`, `features/landing/LandingLayout.tsx`.
Tài liệu: `docs/modules.md` (emr/pharmacy/patient có code, khu web patient).
