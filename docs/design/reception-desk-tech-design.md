# TECHNICAL DESIGN: Màn Lễ tân — Tiếp đón check-in, khách vãng lai, hàng đợi và xử lý yêu cầu đặt bác sĩ

- **BA spec:** `docs/tasks/reception-desk-ba-spec.md` (Approved)
- **Target Component/Layer:** Fullstack — backend module `booking`, `patient`, `schedule`; web `features/admin/reception/`, `features/admin/booking/` (mở rộng hủy `CHECKED_IN`).

## 1. Yêu cầu cốt lõi → đánh đổi → quyết định

| Yêu cầu | Đánh đổi | Quyết định |
|---|---|---|
| Cấp STT `1..N` không trùng trong ca (AC-04, AC-08, AC-19) | Đếm trong app không khóa dễ trùng khi 2 lễ tân bấm cùng lúc | Khóa bi quan dòng `shift` (`SELECT … FOR UPDATE`) trước khi tính `COALESCE(MAX(queue_number), 0) + 1`, kèm unique index `uq_appointment_shift_queue` |
| Chống deadlock khi Check-in / Đổi bác sĩ | Khóa `shift` trước ở luồng A và `appointment` trước ở luồng B gây vòng khóa | Cố định thứ tự khóa mọi luồng: **`appointment` (`lockById`) → `shift` (`lockOrCreateClinicShift` / `lockById`)** |
| Khách vãng lai không chiếm ô giờ hẹn online (AC-09, GĐ-01) | Hàm đếm chỗ cũ `countByShiftIdAndStatusNot(CANCELLED)` đếm cả `WALK_IN` | Tách hàm `countBookedSlotsInShift` loại trừ `CANCELLED`, `NO_SHOW` và `channel = 'WALK_IN'`; unique index `uq_appointment_doctor_slot` (V6) đã loại sẵn `WALK_IN` |
| Hủy khi khách xin về sau check-in (AC-15) | Tạo thêm trạng thái `LEFT` phải sửa CHECK constraint và mọi màn | Mở rộng `AppointmentService.cancel` cho `status ∈ {BOOKED, CHECKED_IN}` chuyển sang `CANCELLED` kèm `cancel_reason`; giữ nguyên `queue_number` để STT ca không lùi |
| Lệch đồng hồ máy trạm lễ tân khi tính phút chờ (AC-16, AC-17) | FE tự lấy `Date.now() - checkedInAt` bị sai nếu giờ Windows lệch | Backend tính sẵn `waitedMinutes` và cờ `waitWarning` theo `Clock` (`Asia/Ho_Chi_Minh`) ngay trong response hàng đợi |
| Tách biệt hoàn toàn với nhánh Bác sĩ | Đụng vào `emr` hoặc `/admin/doctor` gây conflict khi gộp nhánh | Chỉ hiển thị view-only cho `IN_PROGRESS`/`DONE`; đặt toàn bộ FE mới trong `web/src/features/admin/reception/` |

## 2. Database Schema Changes — `V22__reception_desk.sql`

1. **Chống trùng STT trong cùng một ca khám (`appointment`):**
   - `CREATE UNIQUE INDEX IF NOT EXISTS uq_appointment_shift_queue ON appointment (shift_id, queue_number) WHERE queue_number IS NOT NULL;`
2. **Xử lý yêu cầu đặt bác sĩ (`doctor_request`):**
   - `ALTER TABLE doctor_request ADD COLUMN IF NOT EXISTS appointment_id BIGINT REFERENCES appointment (id);`
   - `ALTER TABLE doctor_request ADD COLUMN IF NOT EXISTS reject_reason VARCHAR(255);`
   - `ALTER TABLE doctor_request ADD COLUMN IF NOT EXISTS handled_by_user_id BIGINT REFERENCES users (id);`
   - `ALTER TABLE doctor_request ADD COLUMN IF NOT EXISTS handled_at TIMESTAMPTZ;`
   - `CREATE INDEX IF NOT EXISTS idx_doctor_request_status_date ON doctor_request (status, requested_date, created_at DESC);`

Entity cập nhật: `DoctorRequest` bổ sung `appointmentId`, `rejectReason`, `handledByUserId`, `handledAt`. Không đụng migration V1–V20.

## 3. Processing Flow

### 3.1 Check-in lịch hẹn hôm nay — `POST /api/reception/appointments/{id}/check-in`
1. `lockById(id)` → không có trả 404 `APPOINTMENT_NOT_FOUND`.
2. Kiểm `status == BOOKED` → sai trả 409 `NOT_CHECKIN_ELIGIBLE` (chặn cả `NO_SHOW`, `CANCELLED`, `CHECKED_IN` — AC-06).
3. Kiểm `visitDate.equals(today)` → sai trả 400 `NOT_TODAY` ("Chỉ check-in được lịch hẹn của hôm nay").
4. Lấy ca làm việc `workShift`: nếu hôm nay `!ws.endTime().isAfter(now)` → 400 `SHIFT_ENDED` ("Buổi khám này của hôm nay đã kết thúc").
5. Nếu `a.getDoctorId() == null` (lịch chưa chỉ định — AC-05):
   - Bắt buộc `doctorUserId` (`DOCTOR_REQUIRED`) và `startTime` (`SLOT_REQUIRED`).
   - Kiểm bác sĩ trực buổi đó (`context(today, workShiftId, doctorUserId)`), gọi `schedule.lockOrCreateClinicShift(...)`.
   - Kiểm `startTime` thuộc lưới giờ của ca và chưa qua (`SLOT_INVALID`), kiểm `countScheduledInShift(shift.id()) < shift.maxPatients()` (`SHIFT_FULL`).
   - Gán `shiftId`, `doctorId`, `specialtyId = doctor.specialtyId()`, `startAt`, `designated = false` (GĐ-02).
6. Nếu `a.getDoctorId() != null` (đã có bác sĩ — AC-04): gọi `schedule.lockClinicShift(a.getShiftId())`.
7. Nếu body có `patient` (`ReceptionPatientRequest`): gọi `patients.updateAtReception(a.getPatientId(), req.patient())` (AC-11, AC-12).
8. Tính `nextQueue = appointments.maxQueueNumber(shiftId) + 1`; gán `status = CHECKED_IN`, `checkedInAt = now`, `queueNumber = nextQueue`.
9. `saveAndFlush` (bắt `uq_appointment_doctor_slot` → 409 `SLOT_TAKEN`). Trả `AppointmentRow` (đã mở rộng thêm `queueNumber`, `checkedInAt`, `allergyNote`).

### 3.2 Tiếp nhận khách vãng lai & Cảnh báo tải ca — `POST /api/reception/walk-in`, `GET /api/reception/shift-doctors`
1. `GET /api/reception/shift-doctors?date=&workShiftId=&specialtyId=`: trả danh sách bác sĩ đang trực kèm thông tin tải ca (`roomName`, `waitingCount`, `totalCount`, `maxPatients`, `minutesRemaining`, `endingSoon` khi `≤ 30` phút, `overloaded` khi `totalCount >= maxPatients`) để UI hiện cảnh báo vàng (AC-09).
2. `POST /api/reception/walk-in`:
   - Kiểm buổi `workShiftId` đang bật và hôm nay chưa kết thúc (`SHIFT_ENDED`); kiểm bác sĩ trực (`NOT_ON_SHIFT`), `lockOrCreateClinicShift`.
   - Không kiểm `booking.max_pending_per_phone` (AC-10) và không chặn `max_patients` (GĐ-01).
   - Hồ sơ bệnh nhân: có `patientId` → `requireActive` + khớp SĐT + cập nhật `patientPatch` nếu gửi kèm; không có `patientId` → bắt buộc `newPatient`, gọi `patients.createAtReception(req)` tạo hồ sơ mới độc lập (không tự gộp/ghi đè hồ sơ cũ cùng SĐT — AC-09).
   - Tạo `Appointment`: `visitDate = today`, `workShiftId`, `specialtyId`, `shiftId`, `doctorId`, `startAt = now`, `designated = false`, `channel = WALK_IN`, `status = CHECKED_IN`, `checkedInAt = now`, `queueNumber = maxQueueNumber(shiftId) + 1`, `createdByUserId = me.id()`.

### 3.3 Không đến (`NO_SHOW`) & Hủy khi khách xin về — `POST /api/reception/appointments/{id}/no-show`, `.../cancel`
1. `no-show` (AC-13, AC-14): `lockById(id)`. Phải `status == BOOKED` (sai → 409 `NOT_NOSHOW_ELIGIBLE`) và `!visitDate.isAfter(today)` (lịch tương lai → 400 `TOO_EARLY_FOR_NOSHOW`). Nếu `visitDate.equals(today)`:
   - Có `startAt`: yêu cầu `!nowOffset.isBefore(a.getStartAt())`.
   - Chưa có `startAt`: yêu cầu `!nowTime.isBefore(ws.startTime())`.
   - Chưa tới mốc → 400 `TOO_EARLY_FOR_NOSHOW` ("Chưa tới giờ khám, nếu khách báo hủy sớm hãy dùng chức năng Hủy lịch"). Đạt → `status = NO_SHOW`.
2. `cancel` (AC-15): cho phép khi `status == BOOKED || status == CHECKED_IN`; trạng thái khác → 409 `NOT_CANCELLABLE`.

### 3.4 Hàng đợi phòng khám & Đổi bác sĩ — `GET /api/reception/queue`, `POST /api/reception/appointments/{id}/reassign`
1. `queue?workShiftId=&specialtyId=` (AC-16..18):
   - Lấy các bác sĩ đang trực hôm nay + các ca khám hôm nay có lượt khám `status ∈ {CHECKED_IN, IN_PROGRESS, DONE}`.
   - Ngưỡng `waitWarningMinutes = settings.intValue("queue.wait_warning_minutes", 30)`.
   - Dựng `DoctorQueueCard(doctorUserId, doctorName, specialtyId, specialtyName, roomName, workShiftId, workShiftName, waitingCount, inProgressCount, doneCount, items[])`, mỗi `QueueItem` có `queueNumber`, `patientName`, `patientCode`, `allergyNote`, `channel`, `designated`, `startAt`, `checkedInAt`, `waitedMinutes` (tính theo `Clock` server), `waitWarning`, `status`.
2. `reassign` (AC-19, AC-20):
   - `lockById(id)` → phải `status == CHECKED_IN` và `visitDate.equals(today)` (sai → 409 `NOT_REASSIGNABLE`).
   - Kiểm bác sĩ đích trực cùng `workShiftId` hôm nay (`context`), khác `doctorId` hiện tại (trùng → 400 `SAME_DOCTOR`).
   - `lockOrCreateClinicShift` cho bác sĩ đích.
   - Nếu `channel != WALK_IN`: bắt buộc `startTime` (`SLOT_REQUIRED`), kiểm thuộc lưới giờ & chưa qua (`SLOT_INVALID`), kiểm `countScheduledInShift < maxPatients` (`SHIFT_FULL`), gán `startAt` mới; nếu `WALK_IN` giữ `startAt = now`.
   - Cập nhật `shiftId`, `doctorId`, `specialtyId`, `queueNumber = maxQueueNumber(targetShift.id()) + 1`, `saveAndFlush` (trùng slot → 409 `SLOT_TAKEN`).

### 3.5 Hồ sơ bệnh nhân tại quầy — `GET / PUT /api/reception/patients/{id}`
- `PatientService.getForReception(id)` và `updateAtReception(id, ReceptionPatientRequest)`: kiểm `mergedInto == null`, kiểm `bhytRate ∈ {null, 80, 95, 100}`, `nationalId` (`^\d{12}$` khi có, bắt lỗi trùng → 409 `NATIONAL_ID_EXISTS`), `bhytNumber` (`^([A-Za-z0-9]{10}|[A-Za-z0-9]{15})?$` → 400 `BHYT_NUMBER_INVALID`). Giữ nguyên `ownerUserId`, `relation`, `avatarUrl`, `source`.
- `PatientLite` bổ sung thêm `nationalId`, `address`, `bhytNumber`, `bhytValidTo`, `bhytRate`, `allergyNote` để form Check-in / Walk-in điền sẵn ngay khi chọn hồ sơ mà không tốn thêm request phụ.

### 3.6 Xử lý yêu cầu đặt bác sĩ (`doctor_request`) — `GET / POST /api/reception/doctor-requests...`
1. `GET /api/reception/doctor-requests?status=&q=&page=&size=`: phân trang `Page<StaffDoctorRequestRow>` (mặc định `status=PENDING`), join đọc tên bác sĩ, chuyên khoa, giờ ca.
2. `GET /api/reception/doctor-requests/pending-count`: đếm `status = 'PENDING' AND requested_date >= today` cho badge Tab 3 (AC-01).
3. `POST /api/reception/doctor-requests/{id}/schedule` (AC-22, AC-23): `lockById` trên `doctor_request`, kiểm `status == PENDING` (sai → 409 `REQUEST_ALREADY_HANDLED`); nhận `{date, workShiftId, doctorUserId, startTime, phone, patientId?, newPatient?}` (cho phép đổi bác sĩ/ngày/buổi khách đã đồng ý), gọi `AppointmentService.createDesignatedByStaff(...)` tạo lịch `BOOKED` (`channel = STAFF`, `designated = true`), lưu `status = SCHEDULED`, `appointmentId`, `handledByUserId`, `handledAt`.
4. `POST /api/reception/doctor-requests/{id}/reject` (AC-24): `lockById`, kiểm `status == PENDING`, lưu `status = REJECTED`, `rejectReason` (bắt buộc 1–255 ký tự), `handledByUserId`, `handledAt`.

## 4. API Contract Overview

| Method | Path | Mô tả | Lỗi chính |
|---|---|---|---|
| POST | `/api/reception/appointments/{id}/check-in` | Check-in lịch hôm nay, cấp STT, cập nhật hồ sơ | 400 `NOT_TODAY`/`SHIFT_ENDED`/`DOCTOR_REQUIRED`/`SLOT_REQUIRED`/`SLOT_INVALID`; 409 `NOT_CHECKIN_ELIGIBLE`/`SLOT_TAKEN`/`SHIFT_FULL` |
| POST | `/api/reception/walk-in` | Tiếp nhận khách vãng lai vào thẳng `CHECKED_IN` | 400 `SHIFT_ENDED`/`NOT_ON_SHIFT`/`NO_ROOM`; 409 `NATIONAL_ID_EXISTS` |
| POST | `/api/reception/appointments/{id}/no-show` | Đánh dấu Không đến | 400 `TOO_EARLY_FOR_NOSHOW`; 409 `NOT_NOSHOW_ELIGIBLE` |
| POST | `/api/reception/appointments/{id}/cancel` | Mở rộng hủy cả `BOOKED` và `CHECKED_IN` | 409 `NOT_CANCELLABLE` |
| POST | `/api/reception/appointments/{id}/reassign` | Đổi bác sĩ cho lượt khám `CHECKED_IN` | 400 `SAME_DOCTOR`/`NOT_ON_SHIFT`/`SLOT_REQUIRED`; 409 `NOT_REASSIGNABLE`/`SLOT_TAKEN`/`SHIFT_FULL` |
| GET | `/api/reception/shift-doctors` | Bác sĩ trực kèm tải ca & cờ cảnh báo | — |
| GET | `/api/reception/queue` | Bảng hàng đợi hôm nay + `waitedMinutes` server | — |
| GET/PUT | `/api/reception/patients/{id}` | Xem / sửa nhanh CCCD, BHYT, địa chỉ, dị ứng | 400 `BHYT_RATE_INVALID`/`BHYT_NUMBER_INVALID`; 409 `NATIONAL_ID_EXISTS` |
| GET | `/api/reception/doctor-requests` | Danh sách `doctor_request` phân trang | — |
| GET | `/api/reception/doctor-requests/pending-count` | Số yêu cầu `PENDING` có `requested_date >= today` | — |
| POST | `/api/reception/doctor-requests/{id}/schedule` | Xếp thành lịch hẹn `BOOKED` (`designated=true`) | 409 `REQUEST_ALREADY_HANDLED`/`SLOT_TAKEN`/`TOO_MANY_PENDING` |
| POST | `/api/reception/doctor-requests/{id}/reject` | Từ chối kèm lý do bắt buộc | 409 `REQUEST_ALREADY_HANDLED` |

## 5. Giao diện Web (`web/src/features/admin/reception/`)

- Tách gọn các file (< 250 dòng/file): `api.ts`, `ReceptionPage.tsx` (Tabs 3 khu + badge đếm Tab 3), `TodayCheckInTab.tsx`, `CheckInDialog.tsx`, `WalkInDialog.tsx`, `PatientQuickModal.tsx`, `ClinicQueueTab.tsx`, `ReassignDoctorDialog.tsx`, `DoctorRequestsTab.tsx`, `ScheduleRequestDialog.tsx`, `reception.css`.
- Gắn vào `AdminRoutes.tsx` tại `path="reception"`. Mọi màu sắc dùng biến `var(--ms-*)`, không `box-shadow`.
- Tag cảnh báo dị ứng (`allergyNote`) và cảnh báo thẻ BHYT hết hạn (`bhytValidTo < today`) hiển thị rõ bằng `Tag` / `Alert` chuẩn Ant Design 5.

## 6. Permission Model

- Tất cả API đặt dưới `/api/reception/**` với `@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")`; `DOCTOR`, `PHARMACIST`, `PATIENT` gọi vào bị chặn 403 (`AC-02`).
- Web `/admin/reception` đã nằm trong `RECEPTIONIST_PAGES` của `AdminLayout.tsx` (chỉ `ADMIN` và `RECEPTIONIST` truy cập được).

## 7. Risks & Edge Cases

- **Đua cấp STT / Đua chọn slot:** Đã khóa dòng `shift` (`PESSIMISTIC_WRITE`) + unique index `uq_appointment_shift_queue` và `uq_appointment_doctor_slot`.
- **Transaction hỏng khi nổ `DataIntegrityViolationException`:** Bắt ngoài hoặc ném ngay `ApiException`, tuyệt đối không query tiếp trên cùng Hibernate session sau khi nổ lỗi unique.
- **Lịch hẹn hủy sau khi xếp từ `doctor_request`:** `AppointmentService.cancel` chỉ cập nhật bảng `appointment`, không sửa ngược `doctor_request.status` (giữ nguyên `SCHEDULED` — AC-22).
