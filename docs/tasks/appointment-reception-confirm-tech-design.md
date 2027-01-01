# TECH DESIGN: Lễ tân Xác nhận Lịch Đặt Trước & Đồng bộ Thông báo về App

- **BA Spec:** [appointment-reception-confirm-ba-spec.md](file:///d:/medischedule/docs/tasks/appointment-reception-confirm-ba-spec.md)
- **Trạng thái:** Sẵn sàng triển khai

## 1. Database Migration (Flyway)

File mới: `backend/src/main/resources/db/migration/V53__appointment_reception_confirm.sql`

```sql
ALTER TABLE appointment
    ADD COLUMN IF NOT EXISTS confirmed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS confirmed_by_user_id BIGINT REFERENCES users(id),
    ADD COLUMN IF NOT EXISTS confirm_note VARCHAR(255);

ALTER TABLE notification DROP CONSTRAINT IF EXISTS ck_notification_type;
ALTER TABLE notification ADD CONSTRAINT ck_notification_type
    CHECK (type IS NULL OR type IN (
        'FOLLOW_UP',
        'APPOINTMENT_RESCHEDULED',
        'APPOINTMENT_REASSIGNED',
        'APPOINTMENT_CANCELLED',
        'APPOINTMENT_CONFIRMED',
        'DOCTOR_REQUEST_SCHEDULED',
        'DOCTOR_REQUEST_REJECTED',
        'QUEUE_REORDERED',
        'MEDICATION_REMINDER',
        'APPOINTMENT_CREATED',
        'DOCTOR_REQUEST_CREATED',
        'DOCTOR_VISIT_COMPLETED',
        'PATIENT_CHECKED_IN',
        'LAB_RESULT_READY'
    ));
```

## 2. Backend (`vn.medischedule`)

1. **`Notification.Type`**: Thêm `APPOINTMENT_CONFIRMED`.
2. **`Appointment` entity**: Thêm `confirmedAt`, `confirmedByUserId`, `confirmNote`.
3. **`AppointmentDtos`**:
   - Thêm `ConfirmAppointmentRequest(@Size(max = 255) String note)`.
   - Bổ sung `OffsetDateTime confirmedAt, String confirmedByName, String confirmNote` vào `AppointmentRow`.
   - Bổ sung `OffsetDateTime confirmedAt, String confirmNote` vào `MyAppointment`.
4. **`AppointmentRepository`**:
   - Cập nhật JPQL/native select trong `findRow`, `findMyRow`, `list(...)` trả thêm `confirmedAt`, `confirmedByUserId`/`confirmedByName`, `confirmNote`.
   - Tham số lọc `Boolean confirmed` (null = tất cả, `false` = `confirmedAt IS NULL AND status = 'BOOKED'`, `true` = `confirmedAt IS NOT NULL`).
5. **`ReceptionAppointmentController`**:
   - `POST /api/reception/appointments/{id}/confirm` (`@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")`).
   - `GET /api/reception/appointments` thêm `@RequestParam(required = false) Boolean confirmed`.
6. **`AppointmentService`**:
   - `confirm(Long id, Long staffUserId, ConfirmAppointmentRequest req)`:
     - Lock row `appointments.lockById(id)`.
     - Nếu `status != BOOKED` → `409 Conflict` (`NOT_CONFIRM_ELIGIBLE`).
     - Nếu `confirmedAt != null` → `409 Conflict` (`ALREADY_CONFIRMED`).
     - Gán `confirmedAt = now`, `confirmedByUserId = staffUserId`, `confirmNote`, lưu và gọi `notifyAppointmentRecipients(..., Notification.Type.APPOINTMENT_CONFIRMED, ...)` báo về tài khoản bệnh nhân/người đặt.
   - `createByStaff` & `walkIn`: tự động gán `confirmedAt = now`, `confirmedByUserId = staffUserId`.
   - `checkIn`: nếu `confirmedAt == null`, tự động gán `confirmedAt = now`.

## 3. Web Lễ tân (`web/src/features/admin/booking/`)

- **`api.ts`**: Thêm trường `confirmedAt`, `confirmedByName`, `confirmNote` vào `AppointmentRow`, thêm `confirmed?: boolean` vào `AppointmentFilter`, thêm `receptionApi.confirm(id, note)`.
- **`BookingPage.tsx`**:
  - Thanh lọc: thêm nút chọn nhanh khoảng ngày (**Hôm nay**, **3 ngày tới**, **7 ngày tới**) và Select lọc xác nhận (**Tất cả**, **Chưa xác nhận**, **Đã xác nhận**).
  - Cột **Trạng thái**: với lịch `BOOKED`, hiển thị thêm badge `Đã xác nhận` (xanh) hoặc `Chờ xác nhận` (vàng); nếu `confirmedAt == null` và `now - createdAt >= 20 phút` cho kênh online (`APP`/`WEB`/`GUEST`/`AI`), hiện tag đỏ **`Quá hạn XN`**.
  - Cột **Thao tác** (`width: 132`, giữ không tràn ngang): thêm nút **"Xác nhận"** (mở modal/popconfirm nhập ghi chú xác nhận tùy chọn) cho lịch `BOOKED` chưa xác nhận.

## 4. Mobile App (`mobile/`)

- **`appointment_models.dart`**: Thêm `confirmedAt` (`String?`) và `confirmNote` (`String?`) vào `MyAppointmentModel`.
- **`appointments_tab_screen.dart` & `qr_pass_sheet.dart`**: Hiển thị badge **"Phòng khám đã xác nhận"** (hoặc **"Chờ lễ tân xác nhận"**) cho lịch `BOOKED`.
- **`notifications_screen.dart`**: Nhấn vào thông báo `APPOINTMENT_CONFIRMED` mở chi tiết lịch khám tương ứng với trạng thái đã xác nhận mới nhất.
