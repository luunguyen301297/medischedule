# Tech Design: Bỏ hồ sơ người thân

- **BA spec:** `docs/tasks/remove-patient-relatives-ba-spec.md` (Đã phê duyệt)
- **Flow:** C — Modify. Đổi schema + API contract.

## 1. Database — migration `V26__remove_patient_relation.sql`

Thứ tự trong một migration (Flyway chạy trong transaction):

1. **Giữ lịch đặt hộ cũ trong "Lịch hẹn của tôi" (AC-17):** hồ sơ người thân sắp tách ra không còn owner, nên lịch của
   họ chỉ còn hiện qua `booked_by_user_id`. Lịch cũ trước V23 có thể chưa ghi cột này:
   `UPDATE appointment a SET booked_by_user_id = p.owner_user_id FROM patient p WHERE a.patient_id = p.id AND
   p.relation <> 'SELF' AND p.owner_user_id IS NOT NULL AND a.booked_by_user_id IS NULL;`
2. **Tách hồ sơ người thân (AC-17, GĐ-02):** `UPDATE patient SET owner_user_id = NULL WHERE relation <> 'SELF';`
   (giữ `source`, `phone`, mã BN).
3. `DROP INDEX uq_patient_owner_self;` → `CREATE UNIQUE INDEX uq_patient_owner ON patient (owner_user_id) WHERE
   owner_user_id IS NOT NULL;` (bỏ `idx_patient_owner` vì unique index đã phủ). Sau bước 2 mỗi owner chỉ còn ≤ 1 hồ sơ
   SELF nên index tạo được.
4. `ALTER TABLE patient DROP COLUMN relation;`
5. **Lịch không hồ sơ (AC-07):** `ALTER TABLE appointment ALTER COLUMN patient_id DROP NOT NULL, ADD COLUMN
   patient_name VARCHAR(120);` + `CHECK (patient_id IS NOT NULL OR patient_name IS NOT NULL)`. Chỉ lịch BOOKED / CANCELLED
   / NO_SHOW được thiếu hồ sơ: `CHECK (patient_id IS NOT NULL OR status IN ('BOOKED','CANCELLED','NO_SHOW'))` — chặn
   ở DB việc check-in / khám mà không có hồ sơ (AC-14).

Mock `V24` đã chạy, không sửa; dữ liệu mock CHILD tự được tách ở bước 2.

## 2. Backend

### patient
- `Patient`: bỏ enum `Relation` + field. `PatientProfile` / `PatientRequest` bỏ `relation`.
- `PatientService`:
  - `byOwner` → `ownedBy(userId): Optional<PatientProfile>` (một hồ sơ). Mọi caller đổi theo.
  - `findOrCreateSelf`: bỏ lọc relation.
  - Tạo hồ sơ có `ownerUserId` (admin): map lỗi unique `uq_patient_owner` → 409 `PROFILE_EXISTS` "Tài khoản đã có hồ sơ
    bệnh nhân" (AC-04). Bỏ `SELF_EXISTS`.
  - Thêm `findOrCreateAtReception(ReceptionPatientRequest)`: tìm hồ sơ chưa gộp cùng SĐT + họ tên chuẩn hoá (cùng quy tắc
    `findOrCreateGuest`); có → `updateAtReception`, không → `createAtReceptionFull`. Dùng cho check-in lịch không hồ sơ.

### booking
- `BookingFor.phone`: bỏ `@NotBlank`, giữ `@Pattern("^(0\\d{9})?$")` (AC-09).
- `createByPatient` (AC-06..08, AC-10):
  - `other` có phone → như hiện tại (`findOrCreateGuest`, phone giới hạn = SĐT người khám).
  - `other` không phone → SĐT tài khoản (thiếu → `PHONE_REQUIRED`); `place` nhận supplier trả `null` patient và
    `patientName = other.fullName.trim()`. Giới hạn lịch chờ tính theo `booker_phone` như mọi lịch (kiểm lại hàm đếm theo
    phone không JOIN patient).
  - Kiểm lịch trùng của cùng hồ sơ (nếu có) bỏ qua khi patient null.
- `Appointment`: thêm `patientName`; `patientId` nullable.
- `checkIn` (AC-14, AC-15): nếu `a.patientId == null` → bắt buộc `req.patient` (không có → 400 `PATIENT_REQUIRED`), gọi
  `patients.findOrCreateAtReception`, gán `patientId`; ngược lại giữ như cũ.
- `noShow` / `cancel` / `cancelByPatient` / `rescheduleByPatient`: không đụng patient → chạy được với lịch không hồ sơ
  (AC-12, AC-16). `cancelByPatient` / đổi lịch dùng `patients.isOwnedBy(null, …)` → false, phạm vi vẫn qua
  `booked_by_user_id`.
- `AppointmentRepository` (read-model): `JOIN patient` → `LEFT JOIN patient` ở `ROW_FROM`, `MY_SELECT`;
  `p.full_name` → `COALESCE(p.full_name, a.patient_name)`; `ROW_FILTER` tìm tên theo cả `a.patient_name`. Hàng đợi
  (`findQueueRows`) giữ `JOIN` vì đã check-in luôn có hồ sơ. `MY_SELECT` bỏ `p.relation`, giữ `owned`.
- `MyAppointment.relation` → đổi thành `forSelf: boolean` (= `owned`); `MyPerson(patientId nullable, key, fullName,
  forSelf)`. Bộ lọc người khám: "Bản thân" + mỗi người đặt hộ; người không hồ sơ gom theo `patient_name` (key =
  `"name:" + tên chuẩn hoá`), có hồ sơ theo `patientId` (AC-11, GĐ-05).
- `AppointmentRow.patientId/patientCode` nullable; web hiện "Chưa có hồ sơ" khi null (AC-13).

### emr
- `history(userId)`: bỏ tham số `patientId`, lấy `ownedBy(userId)` (AC-05, AC-19). `PatientCard` bỏ `relation`.
  Endpoint `GET /patient/history?patientId=` bỏ query param (giữ tương thích: bỏ qua nếu gửi).
- `requireRecord`: kiểm sở hữu qua hồ sơ của tài khoản như cũ — lịch đặt hộ không xem được bệnh án (GĐ-03).

## 3. Web
- `admin/staff/PatientProfileDialog.tsx`: một hồ sơ (`profile` thay `profiles[]`), bỏ dòng/nhãn Quan hệ, nút "Tạo hồ sơ
  đi khám" khi chưa có (AC-01..03). `api.ts` bỏ `PatientRelation`.
- `patient/`: `labels.ts` bỏ `RELATION_LABEL`, thêm nhãn `forSelf ? 'Bản thân' : 'Đặt hộ'`; `AppointmentCard`,
  `RescheduleDialog`, `MyAppointmentsPage` (bộ lọc theo `MyPerson.key`), `HistoryPage` bỏ bộ chọn hồ sơ.
- Form đặt lịch phần "đặt cho người khác": SĐT không bắt buộc, gợi ý "Để trống nếu người khám không có số điện thoại".
- `admin/reception`: `TodayCheckInTab` / danh sách hiện "Chưa có hồ sơ" khi `patientId` null; `CheckInDialog` khi không có
  hồ sơ thì không gọi `getPatient`, mở `PatientFormFields` điền sẵn họ tên lịch + SĐT liên lạc, gửi `patient` bắt buộc.

## 4. Test
- Sửa test đang dùng `relation`: `PatientAreaIntegrationTest`, `PatientServiceTest`, `PatientAppointmentServiceTest`,
  `WebBookingIntegrationTest`, `PatientRescheduleIntegrationTest`.
- Thêm: đặt hộ không SĐT (lịch không hồ sơ, Lịch hẹn của tôi, hủy); check-in lịch không hồ sơ (thiếu patient → 400,
  có → gắn hồ sơ có sẵn cùng SĐT+tên / tạo mới); admin tạo hồ sơ thứ hai → 409; migration V26 trên DB `qa_*` có mock V24
  (BN000004 thành độc lập, lịch vẫn hiện cho chủ tài khoản).

## 5. Truy vết AC
AC-01..04 → §2 patient, §3 admin · AC-05, AC-19 → §2 emr, §3 HistoryPage · AC-06..10 → §2 booking createByPatient, §3 form
· AC-11, AC-12 → §2 MyAppointment, MY_SELECT · AC-13..16 → §2 checkIn, ROW_FROM, §3 reception · AC-17, AC-18 → §1.
