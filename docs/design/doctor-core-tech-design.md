# TECHNICAL DESIGN: Khu Bác sĩ — Lô 1 (D3, D1, D2, D5)

- **Target Component/Layer:** Fullstack (Backend Spring Boot 3 modular monolith + PostgreSQL/Flyway `V40` + Frontend React 18 / Ant Design 5 lazy module `web/src/features/doctor`).
- **BA Spec:** [`docs/tasks/doctor-core-ba-spec.md`](../tasks/doctor-core-ba-spec.md) (`Status: Approved`).

---

## 1. Database Schema Changes (`V40__doctor_core.sql`)

Schema lõi tại `V6__clinic_core_schema.sql` đã có sẵn phần lớn bảng nghiệp vụ (`appointment`, `medical_record`, `lab_order`, `prescription`, `prescription_item`, `care_plan`, `audit_log`). Chỉ bổ sung phần còn thiếu và nới ràng buộc nháp cho `medical_record`:

1. **`appointment`:**
   - `call_count SMALLINT NOT NULL DEFAULT 0 CHECK (call_count >= 0)`: số lần bác sĩ gọi số/nhắc gọi cho lượt khám.
   - `last_called_at TIMESTAMPTZ`: thời điểm gọi loa/gọi số gần nhất (đồng bộ màn hình gọi số công khai).
   - Partial unique index `uq_appointment_doctor_in_progress ON appointment (doctor_id) WHERE status = 'IN_PROGRESS'`: ép ở mức DB mỗi bác sĩ chỉ có tối đa 1 lượt khám đang diễn ra tại một thời điểm (AC-06).
2. **`medical_record`:**
   - `ALTER COLUMN symptoms DROP NOT NULL`, `ALTER COLUMN diagnosis DROP NOT NULL`: cho phép lưu nháp bệnh án trước khi có chẩn đoán/triệu chứng đầy đủ (AC-12); điều kiện bắt buộc `icd10_code` và `diagnosis` được kiểm ở service khi ký bệnh án (AC-17, AC-18).
   - `medical_history TEXT`: tiền sử bệnh lý ghi nhận trong lượt khám (AC-12).
   - `signed_by BIGINT REFERENCES staff (id)`: nhân sự bác sĩ ký xác nhận bệnh án.
3. **`prescription`:**
   - `allergy_override_reason VARCHAR(500)`: lý do lâm sàng bắt buộc khi bác sĩ xác nhận kê/ký đơn dù hệ thống phát hiện cảnh báo dị ứng hoặc trùng hoạt chất (AC-19, AC-21).
4. **`prescription_item`:**
   - `substitute_note VARCHAR(500)`: ghi chú duyệt/từ chối của bác sĩ (bắt buộc khi từ chối đề xuất thay thế từ dược sĩ, AC-23).
   - `substitute_decided_by BIGINT REFERENCES staff (id)` và `substitute_decided_at TIMESTAMPTZ`: lưu vết bác sĩ và thời điểm xử lý đề xuất thay thế.
5. **Entity sync (cùng commit với `V40`):** Cập nhật các entity JPA `Appointment`, `MedicalRecord`, `Prescription`, `PrescriptionItem` khớp 100% cột mới để qua `spring.jpa.hibernate.ddl-auto: validate`.

---

## 2. Processing Flow / Sequence & Kiến trúc Module

Giữ đúng ranh giới module (không gọi chéo repository, mọi giao tiếp qua service theo đồ thị phụ thuộc một chiều không vòng lặp):

```
common / auth / system (AuditLogService, SystemSettingService)
   ^
clinic (ClinicCatalogService)  ·  patient (PatientService)  ·  schedule (WorkScheduleService)  ·  storage  ·  billing (PriceListService)
   ^
booking (AppointmentService, QueueDisplayService, QueueEventHub)  ·  aftercare (CarePlanService)
   ^
pharmacy (PrescriptionService, PharmacyService)
   ^
emr (DoctorEmrService, EmrService)
```

- **Luồng D3 — Hàng đợi & Màn hình gọi số (`booking`):**
  1. `DoctorQueueController` nhận request của `DOCTOR` → lấy `staffId` từ `ClinicCatalogService.requireDoctorStaff(me.id())`.
  2. `callNext` / `callAppointment`: khóa dòng `Appointment` (`PESSIMISTIC_WRITE`), kiểm tra không có ca `IN_PROGRESS` nào khác của `staffId`, chuyển `status = IN_PROGRESS`, đặt `startedAt = now` (nếu null), tăng `callCount` thêm 1, cập nhật `lastCalledAt = now`. Bắt `DataIntegrityViolationException` (nếu đụng `uq_appointment_doctor_in_progress` khi click đúp/song song) → ném `409 DOCTOR_BUSY`.
  3. `recallPatient`: khóa dòng, cho phép trên `CHECKED_IN` hoặc `IN_PROGRESS` thuộc `staffId` hôm nay, tăng `callCount`, cập nhật `lastCalledAt = now` và phát sự kiện màn hình gọi số.
  4. `markDoctorNoShow`: khóa dòng, yêu cầu `status IN (CHECKED_IN, IN_PROGRESS)`, `visitDate == today`, `doctorId == staffId`, và `callCount >= 3` (thiếu → `409 CALL_COUNT_INSUFFICIENT`), chuyển `status = NO_SHOW` (nếu đang `IN_PROGRESS` thì giải phóng trạng thái đang khám cho ca kế tiếp).
  5. `transferDoctor`: khóa dòng, yêu cầu `status IN (CHECKED_IN, IN_PROGRESS)`, `visitDate == today`, `doctorId == staffId`. Kiểm tra bác sĩ đích đang trực cùng buổi hôm nay, khác bác sĩ hiện tại, buổi khám chưa kết thúc (`SHIFT_ENDED`). Với kênh không phải `WALK_IN`: nếu có `startTime` thì kiểm tra ô giờ trống trong `WorkScheduleService` + `AppointmentRepository`; nếu không truyền `startTime` thì tự chọn ô giờ trống khả dụng sớm nhất trong ca đích (hết slot → `409 SHIFT_FULL`). Đưa lượt khám về `CHECKED_IN`, xóa `startedAt`, reset `callCount = 0`, `lastCalledAt = null`, gán `shiftId`, `doctorId`, `specialtyId`, `queueNumber = MAX + 1`, `designationFee = 0`, ghi `AuditLog` (`APPOINTMENT_TRANSFER`).
  6. `QueueEventHub` (in-memory `CopyOnWriteArrayList<SseEmitter>` theo mẫu `SupportEventHub`) phát sự kiện cập nhật tới màn hình công khai `/api/public/queue-display/stream` sau khi transaction commit (`TransactionSynchronizationManager.registerSynchronization`).

- **Luồng D1 — Khám bệnh, Cận lâm sàng & Kế hoạch mạn tính (`emr` + `aftercare` + `storage`):**
  1. `DoctorEmrService.visitDetail(userId, appointmentId)`: xác minh quyền truy cập lượt khám (bác sĩ phụ trách hoặc `ADMIN` được xem). Trả về thông tin bệnh nhân (kèm `allergyNote`, BHYT), thông tin lượt khám, `MedicalRecord` hiện tại (hoặc trống nếu chưa lưu), danh sách `LabOrder` (chưa hủy), đơn thuốc hiện tại (kể cả `DRAFT`), và các `CarePlan` `ACTIVE` của bệnh nhân.
  2. `saveRecordDraft`: kiểm tra lượt khám `IN_PROGRESS` thuộc bác sĩ hiện tại và `signedAt == null`. Kiểm tra ngưỡng sinh hiệu hợp lệ (`temp` 30–45°C, `spo2` 0–100%, `pulse` 20–250, `weight` > 0–500) và `followUpDate > visitDate` (nếu có). Lưu/cập nhật `MedicalRecord`.
  3. `createLabOrder` / `cancelLabOrder`: xác thực dịch vụ từ `PriceListService` có `type == LAB` và `active == true`; tạo `LabOrder(ORDERED)`. Hủy chỉ cho phép khi `ORDERED` và bệnh án chưa ký.
  4. `recordLabResult`: lưu `resultText`, `resultValues` (JSON danh sách chỉ số hợp lệ), và file đính kèm (nếu có) qua `StorageService.uploadPrivate(file, "lab", ALLOWED_LAB_TYPES, 10MB, ...)` (`image/png`, `image/jpeg`, `image/webp`, `application/pdf`), chuyển `LabOrder.status = DONE`, `resultAt = now`. File đọc lại qua `/api/doctor/lab-orders/{id}/file` (và bệnh nhân vẫn đọc qua `/api/patient/records/...`).
  5. `createCarePlan`: gọi `CarePlanService.createForDoctor(patientId, staffId, req)` tạo `CarePlan(ACTIVE)` với mã ICD-10, mảng ngưỡng `[{metric, warn, critical}]` và khung giờ nhắc `["HH:mm"]`.
  6. `signAndCompleteVisit`: khóa `Appointment`, kiểm tra `IN_PROGRESS` thuộc bác sĩ, kiểm tra `MedicalRecord` đã có `icd10Code` và `diagnosis` không rỗng (`400 RECORD_INCOMPLETE`), kiểm tra không có `Prescription` đang ở trạng thái `DRAFT` còn dòng thuốc chưa ký (`409 PRESCRIPTION_NOT_SIGNED` — buộc ký đơn hoặc xóa hết dòng nháp trước khi đóng ca). Đặt `MedicalRecord.signedAt = now`, `signedBy = staffId`, chuyển `Appointment.status = DONE`, `finishedAt = now`, phát sự kiện cập nhật hàng đợi.

- **Luồng D2 — Kê đơn, Kiểm tra dị ứng, Sao chép đơn, Ký số & Duyệt thay thế (`pharmacy`):**
  1. `PrescriptionService.saveDraft(userId, appointmentId, req)`: kiểm tra lượt khám `IN_PROGRESS` thuộc bác sĩ, đơn chưa `SIGNED`/`DISPENSED`. Tạo mới `Prescription(DRAFT)` nếu chưa có, thay danh sách `PrescriptionItem` bằng các thuốc `active = true`.
  2. **Kiểm tra an toàn bắt buộc (`safetyCheck`):** Chuẩn hóa không dấu + chữ thường (`Normalizer` bỏ dấu tiếng Việt) để đối chiếu `drug.name` và `drug.activeIngredient` với `patient.allergyNote` (tách token/cụm từ dị ứng) và phát hiện 2+ dòng thuốc có cùng `activeIngredient` chuẩn hóa trong cùng đơn. Trả về danh sách cảnh báo ngay trong response của draft và preview check.
  3. `copyFromPrescription(userId, appointmentId, sourcePrescriptionId)`: xác thực đơn nguồn thuộc cùng `patientId` và `status != DRAFT`; lọc các thuốc còn `active = true`, nạp vào đơn nháp và chạy lại `safetyCheck`.
  4. `signPrescription(userId, appointmentId, SignPrescriptionRequest req)`: khóa `Prescription`, bắt buộc có ít nhất 1 dòng thuốc (`400 EMPTY_PRESCRIPTION`). Chạy lại `safetyCheck`; nếu có cảnh báo dị ứng hoặc trùng hoạt chất mà `req.overrideReason()` rỗng → `409 ALLERGY_OR_INTERACTION_WARNING` (kèm chi tiết cảnh báo). Nếu hợp lệ → sinh mã `nationalRxCode` duy nhất (định dạng `RX` + `yyMMdd` + mã ngẫu nhiên/id `06d`), đặt `status = SIGNED`, `signedAt = now`, lưu `allergyOverrideReason` (nếu có).
  5. `decideSubstitution(userId, prescriptionId, itemId, SubstituteDecisionRequest req)`: khóa `Prescription` (`PESSIMISTIC_WRITE`), kiểm tra `status == SIGNED` (`409` nếu đã `DISPENSED`), kiểm tra `item.substituteStatus == PENDING`, kiểm tra bác sĩ phụ trách lượt khám hoặc `ADMIN` (hoặc bác sĩ cùng phòng/chuyên khoa? Theo thiết kế: đúng bác sĩ phụ trách lượt khám hoặc `ADMIN`). Nếu `REJECTED` bắt buộc `note` (1–500 ký tự). Nếu `APPROVED` chạy lại kiểm tra dị ứng cho `substituteDrug` trước khi cho duyệt (nếu dị ứng và chưa có xác nhận thì cảnh báo/chặn). Cập nhật `substituteStatus`, `substituteNote`, `substituteDecidedBy`, `substituteDecidedAt`.

- **Luồng D5 — Tra cứu EMR & Trích sao (`emr` + `patient` + `system`):**
  1. `DoctorEmrService.searchPatients(q)`: chuẩn hóa chuỗi tìm kiếm theo `patientCode`, `nationalId`, `phone` (tối đa 20 hồ sơ `mergedInto IS NULL`).
  2. `DoctorEmrService.patientEmr(userId, patientId)`: nạp `PatientProfile` (gồm `allergyNote`, BHYT) + danh sách lượt khám `DONE` có `signedAt != null` + kết quả xét nghiệm + đơn thuốc đã ký/phát + `CarePlan` hiện tại. Ghi ngay `AuditLogService.log(userId, "RECORD_VIEW", "patient", patientId, ...)`.
  3. `DoctorEmrService.exportRecord(userId, appointmentId)`: xác minh bệnh án đã ký (`signedAt != null`), ghi `AuditLogService.log(userId, "RECORD_EXPORT", "medical_record", appointmentId, ...)`, trả về `RecordDetail` đầy đủ để FE mở bản xem trước chuẩn in `@media print`.

---

## 3. API Contract Overview

Tất cả API nghiệp vụ bác sĩ đặt dưới prefix `/api/doctor/**` (chỉ `DOCTOR` và `ADMIN` — trừ màn hình gọi số công khai ở `/api/public/**`):

| Nhóm | Method & Path | Mục đích |
|---|---|---|
| Hàng đợi (`D3`) | `GET /api/doctor/queue?date=&workShiftId=` | Hàng đợi theo ca trực hôm nay của bác sĩ |
| Hàng đợi (`D3`) | `POST /api/doctor/queue/call-next` | Gọi bệnh nhân `CHECKED_IN` tiếp theo vào khám (`IN_PROGRESS`) |
| Hàng đợi (`D3`) | `POST /api/doctor/appointments/{id}/call` | Gọi bệnh nhân `CHECKED_IN` cụ thể vào khám (`IN_PROGRESS`, `callCount++`) |
| Hàng đợi (`D3`) | `POST /api/doctor/appointments/{id}/recall` | Nhắc gọi loa (`CHECKED_IN` / `IN_PROGRESS`, tăng `callCount` 1→3+, cập nhật màn hình gọi số) |
| Hàng đợi (`D3`) | `POST /api/doctor/appointments/{id}/no-show` | Đánh dấu vắng mặt (yêu cầu `callCount >= 3`) |
| Hàng đợi (`D3`) | `GET /api/doctor/appointments/{id}/transfer-options` | Danh sách bác sĩ đang trực cùng buổi hôm nay + slot trống |
| Hàng đợi (`D3`) | `POST /api/doctor/appointments/{id}/transfer` | Chuyển phòng khám / bác sĩ khác cùng buổi |
| Công khai (`D3`) | `GET /api/public/queue-display?specialtyId=&roomId=` | Dữ liệu màn hình gọi số khu chờ |
| Công khai (`D3`) | `GET /api/public/queue-display/stream` | SSE cập nhật màn hình gọi số theo thời gian thực |
| Khám bệnh (`D1`) | `GET /api/doctor/visits/{appointmentId}` | Chi tiết phiên khám (hồ sơ BN, bệnh án, CLS, đơn thuốc, tiền sử/lần trước) |
| Khám bệnh (`D1`) | `PUT /api/doctor/visits/{appointmentId}/record` | Lưu nháp bệnh án (triệu chứng, tiền sử, sinh hiệu, ICD-10, chẩn đoán, lời dặn, tái khám) |
| Khám bệnh (`D1`) | `POST /api/doctor/visits/{appointmentId}/complete` | Ký bệnh án & hoàn tất lượt khám (`DONE`) |
| Cận lâm sàng (`D1`) | `GET /api/doctor/lab-services` | Danh mục dịch vụ loại `LAB` đang hoạt động |
| Cận lâm sàng (`D1`) | `POST /api/doctor/visits/{appointmentId}/lab-orders` | Tạo chỉ định cận lâm sàng (`ORDERED`) |
| Cận lâm sàng (`D1`) | `DELETE /api/doctor/lab-orders/{id}` | Hủy chỉ định khi còn `ORDERED` |
| Cận lâm sàng (`D1`) | `PUT /api/doctor/lab-orders/{id}/result` (multipart/json hoặc JSON + upload file) | Nhập kết luận, chỉ số & đính kèm tệp ảnh/PDF (`DONE`) |
| Cận lâm sàng (`D1`) | `GET /api/doctor/lab-orders/{id}/file` | Tải / xem tệp kết quả cận lâm sàng |
| Mạn tính (`D1`) | `POST /api/doctor/patients/{patientId}/care-plans` | Lập kế hoạch theo dõi bệnh mạn tính (`ACTIVE`) |
| Kê đơn (`D2`) | `GET /api/doctor/drugs?q=` | Tìm thuốc đang kinh doanh kèm tồn kho khả dụng |
| Kê đơn (`D2`) | `PUT /api/doctor/visits/{appointmentId}/prescription` | Lưu nháp đơn thuốc + chạy kiểm tra dị ứng/trùng hoạt chất |
| Kê đơn (`D2`) | `GET /api/doctor/patients/{patientId}/prescriptions/history` | Danh sách đơn cũ đã ký/cấp để sao chép |
| Kê đơn (`D2`) | `POST /api/doctor/visits/{appointmentId}/prescription/copy/{sourcePrescriptionId}` | Sao chép đơn cũ vào đơn nháp hiện tại |
| Kê đơn (`D2`) | `POST /api/doctor/visits/{appointmentId}/prescription/sign` | Ký số đơn thuốc (cấp `nationalRxCode`, khóa sửa gốc) |
| Kê đơn (`D2`) | `GET /api/doctor/substitutions?status=PENDING` | Danh sách đề xuất thuốc thay thế từ dược sĩ (`DS1`) |
| Kê đơn (`D2`) | `POST /api/doctor/prescriptions/{rxId}/items/{itemId}/substitute-decision` | Duyệt (`APPROVED`) hoặc từ chối (`REJECTED`) thay thế |
| Tra cứu EMR (`D5`) | `GET /api/doctor/emr/patients?q=` | Tìm bệnh nhân theo Mã BN / CCCD / SĐT |
| Tra cứu EMR (`D5`) | `GET /api/doctor/emr/patients/{patientId}` | Xem EMR đầy đủ (tự động ghi `AuditLog` `RECORD_VIEW`) |
| Tra cứu EMR (`D5`) | `GET /api/doctor/emr/records/{appointmentId}` | Chi tiết bệnh án đã ký |
| Tra cứu EMR (`D5`) | `POST /api/doctor/emr/records/{appointmentId}/export` | Trích sao bệnh án chuẩn in + ghi `AuditLog` `RECORD_EXPORT` |

---

## 4. Permission Model

- **Tầng URL (`SecurityConfig`):** `/api/public/queue-display/**` thuộc `PUBLIC` (`permitAll()`), hỗ trợ `DispatcherType.ASYNC` cho SSE; toàn bộ `/api/doctor/**` yêu cầu đã xác thực.
- **Tầng Method (`@PreAuthorize`):** Mọi controller trong khu bác sĩ đặt `@PreAuthorize("hasAnyRole('DOCTOR','ADMIN')")`.
- **Kiểm tra sở hữu & quyền nghiệp vụ ở Service:**
  - Thao tác thay đổi trạng thái hàng đợi, khám bệnh, lưu/ký bệnh án, kê/ký đơn thuốc, duyệt thay thế chỉ cho phép khi bác sĩ đang đăng nhập là bác sĩ phụ trách lượt khám đó (`appointment.doctorId == staff.id`, ngoại trừ thao tác tra cứu EMR `D5` mở cho mọi `DOCTOR`/`ADMIN` kèm ghi `AuditLog`, và thao tác nhập kết quả CLS cho phép `DOCTOR` phụ trách hoặc `ADMIN`).
  - Tài khoản `ADMIN` không có hồ sơ `staff` hoặc không trực ca hôm nay được xem khu `/doctor/emr`, `/doctor/substitutions` và `/queue-display`, nhưng không thể bấm gọi khám/ký bệnh án thay ca trực của bác sĩ khác.
- **Frontend (`web/src/app/router.tsx`, `HomePage.tsx`, `DoctorLayout.tsx`):**
  - `HomePage.tsx`: `DOCTOR` tự chuyển hướng về `/doctor`.
  - `DoctorLayout.tsx`: chỉ cho `DOCTOR` và `ADMIN` truy cập `/doctor/*`; vai trò khác chuyển về `/`.
  - `AdminRoutes.tsx`: route `/admin/doctor` chuyển hướng về `/doctor`.

---

## 5. Risks & Edge Cases

1. **Đua nhau gọi 2 bệnh nhân cùng lúc (double-click / 2 tab):** Chặn kép bằng kiểm tra trong transaction + DB partial unique index `uq_appointment_doctor_in_progress` trên `(doctor_id) WHERE status = 'IN_PROGRESS'`, bắt `DataIntegrityViolationException` → trả `409 DOCTOR_BUSY`.
2. **Đua nhau khi chuyển phòng khám hoặc lễ tân check-in/đổi bác sĩ đồng thời:** Dùng `@Lock(PESSIMISTIC_WRITE)` trên `Appointment` và `Shift` đích (tương tự `AppointmentService.reassignDoctor`), bắt `uq_appointment_doctor_slot` → `409 SLOT_TAKEN`.
3. **Gọi lại vs gọi khám nhầm:** API `/call` tách rõ hành vi: nếu bệnh nhân đang `CHECKED_IN` và bác sĩ bấm "Gọi khám" (khi chưa có ca `IN_PROGRESS`) thì vào `IN_PROGRESS`; còn thao tác "Nhắc gọi (1→3 lần)" dùng endpoint hoặc tham số `announceOnly=true` để tăng `callCount` mà vẫn giữ `CHECKED_IN` nhằm phục vụ quy tắc đủ 3 lần gọi mới được đánh dấu `NO_SHOW`. (Thậm chí rõ ràng hơn: `POST /api/doctor/appointments/{id}/call` để gọi vào khám `IN_PROGRESS`, và `POST /api/doctor/appointments/{id}/recall` riêng cho nhắc gọi tăng `callCount` — không bao giờ nhập nhằng!).
4. **Ký bệnh án khi còn đơn thuốc nháp (`DRAFT`):** Kiểm tra trong `signAndCompleteVisit` trước khi đóng ca; nếu đơn thuốc ở trạng thái `DRAFT` còn ít nhất 1 dòng thuốc thì từ chối với thông báo tiếng Việt rõ ràng để tránh bác sĩ quên ký đơn khiến dược sĩ không thấy đơn.
5. **Cảnh báo dị ứng tiếng Việt có dấu / không dấu (`D2`):** Chuẩn hóa Unicode NFD bỏ dấu + lowercase khi so khớp từ khóa trong `patient.allergyNote` với `drug.name` và `drug.activeIngredient`; tách theo dấu phẩy/chấm phẩy/xuống dòng và bỏ qua từ quá ngắn (< 3 ký tự) để hạn chế cảnh báo giả nhưng không bỏ sót hoạt chất chính.
6. **Upload tệp kết quả xét nghiệm (`D1`) & rò rỉ file:** Giới hạn kích thước (10 MB) và MIME type (`image/png`, `image/jpeg`, `image/webp`, `application/pdf`), lưu trong `private/lab/{uuid}.{ext}` trên MinIO nên không bao giờ truy cập được qua `/api/public/files/**`; chỉ đọc qua endpoint có kiểm quyền của bệnh nhân hoặc bác sĩ/admin.
7. **SSE `SseEmitter` trên Spring Security + timeout:** Cấu hình `DispatcherType.ASYNC` đã có sẵn trong `SecurityConfig`; đặt heartbeat/timeout hợp lý (5 phút) và xóa emitter khi `onCompletion`/`onTimeout`/`onError` để không rò rỉ bộ nhớ.
8. **Không để vòng phụ thuộc bean Spring:** Kiểm tra chặt hướng phụ thuộc `emr → pharmacy → booking → clinic/patient/schedule → system`; tuyệt đối không để `booking` gọi `emr`/`pharmacy` hoặc `pharmacy` gọi `emr`.
