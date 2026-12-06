# TECHNICAL DESIGN: Tab "Hồ sơ bệnh án" (khu bệnh nhân)

BA spec: [`docs/tasks/patient-medical-profile-ba-spec.md`](../tasks/patient-medical-profile-ba-spec.md). Flow C: thiết kế
gọn, TL duyệt trước khi code. Không đổi schema (chỉ thêm migration dữ liệu mẫu).

## 1. Quyết định

| # | Vấn đề | Chọn | Lý do |
|---|---|---|---|
| D1 | Đổi SĐT + họ tên đồng bộ tài khoản (AC-08b, GĐ-01) | `PatientService.updateMine` gọi method public mới `AuthService.updateContact(userId, fullName, phone)` trong **cùng transaction** | `patient` đã phụ thuộc `auth` (nghe `UserCreatedEvent`); `auth` không phụ thuộc `patient` → không vòng. Cùng transaction: trùng SĐT tài khoản → rollback cả hồ sơ (AC-08b "không lưu gì") |
| D2 | Mức hưởng BHYT (AC-06, AC-09) | Request **không có** `bhytRate`; service so số thẻ (chuẩn hoá in hoa) với số cũ, khác → `bhytRate = null` | Không tin client; quầy xác nhận lại |
| D3 | Quy tắc kiểm hồ sơ | Dùng lại `validateBhyt`, regex CCCD/SĐT/giới tính trong `PatientDtos` (như `ReceptionPatientRequest`) | Một nguồn quy tắc với quầy lễ tân (AC-07) |
| D4 | Tổng hợp bệnh án | Một endpoint `GET /api/patient/records/summary` trong `emr`, 3 query theo `patient_id` (không N+1) | Phạm vi = lượt DONE + `signed_at` như `findHistoryRows` (AC-21) |
| D5 | Biểu đồ | Component SVG tự viết `shared/ui/TrendChart.tsx`, không thêm thư viện | Chỉ cần đường + vùng tham chiếu + điểm nổi bật; màu lấy `var(--ms-*)`; tránh thêm ~300KB+ |
| D6 | Nhóm chỉ số & tách số | Server trả điểm thô (giá trị chuỗi); **web** nhóm theo `code+unit` (fallback tên dịch vụ, GĐ-06), parse số, tách huyết áp `120/80` | Logic hiển thị, dữ liệu nhỏ (GĐ-04); server giữ đơn giản |

## 2. API

### 2.1 `GET /api/patient/profiles/me` — hồ sơ của tài khoản

`PatientSelfController`, `hasRole('PATIENT')`. Trả `PatientProfile` (DTO sẵn có, đủ mọi trường AC-04) + `bhytExpired`;
chưa có hồ sơ → `204` (web hiện trạng thái trống AC-03). Dùng `PatientService.ownedBy(me.id())`.

### 2.2 `PUT /api/patient/profiles/me` — bệnh nhân tự cập nhật

Body `SelfPatientRequest` (record mới trong `PatientDtos`):
`fullName` (@NotBlank, ≤150), `dateOfBirth` (@PastOrPresent), `gender` (Nam|Nữ|Khác|rỗng), `phone` (@NotBlank `^0\d{9}$`),
`nationalId` (`^(\d{12})?$`), `address` (≤255), `bhytNumber`, `bhytValidTo`, `allergyNote` (≤1000).

`PatientService.updateMine(userId, req)` (`@Transactional`):
1. `ownedBy(userId)` → không có → 404 `PATIENT_NOT_FOUND` (AC-12: không nhận id từ client, chỉ hồ sơ của chính tài khoản).
2. `validateBhyt(bhytNumber, null)`; CCCD trùng hồ sơ khác → 409 `NATIONAL_ID_EXISTS` "CCCD đã thuộc hồ sơ khác, vui lòng
   liên hệ quầy lễ tân" (AC-08).
3. `authService.updateContact(userId, fullName, phone)`: phone khác số cũ và `users.existsByPhone` → 409 `PHONE_EXISTS`
   "Số điện thoại đã được tài khoản khác sử dụng"; set `fullName`, `phone`; publish `UserUpdatedEvent` (listener staff không
   khớp user bệnh nhân → không làm gì).
4. Áp trường; `bhytNumber` in hoa; khác số cũ → `bhytRate = null` (D2). Trả `PatientProfile`.

Ghi chú: `GET /api/patient/profiles` (danh sách) giữ nguyên.

### 2.3 `GET /api/patient/records/summary`

`PatientRecordController`, `EmrService.summary(userId)`. Chưa có hồ sơ → `{diagnoses:[],medications:[],labs:[],vitals:[]}`.

```
RecordSummary {
  diagnoses:   [{appointmentId, visitDate, specialtyName, doctorName, icd10Code, diagnosis, followUpDate}]  // = findHistoryRows
  medications: [{appointmentId, visitDate, drugName, activeIngredient, unit, dosage, days, quantity, substituted}]
  labs:        [{appointmentId, visitDate, serviceName, code, value, unit, refLow, refHigh, flag}]  // mỗi giá trị một dòng
  vitals:      [{appointmentId, visitDate, bp, pulse, temp, spo2, weight}]  // lượt có ít nhất 1 sinh hiệu
}
```

Truy vấn (đều lọc `a.patient_id = :pid AND a.status='DONE' AND mr.signed_at IS NOT NULL`, mới nhất trước):
- diagnoses: dùng lại `findHistoryRows`.
- medications: method mới `PrescriptionService.itemsForPatient(patientId)` (module `pharmacy` tự query bảng của mình, nhận
  danh sách `appointmentId` đã ký từ emr để không join chéo `medical_record`): `rx.status <> 'DRAFT'`.
- labs: `LabOrderRepository.findDoneForPatient(patientId)` — `lo.status='DONE'`, join `medical_record` đã ký; `result_values`
  JSON tách bằng `EmrService` như `toLab` hiện có.
- vitals: `MedicalRecordRepository.findVitalsForPatient(patientId)` trả `appointmentId, visitDate, vital_signs`; parse bằng
  `vitals()` sẵn có, bỏ lượt rỗng hết.

Index: `appointment(patient_id)` đã có (dùng bởi lịch sử); `lab_order(appointment_id)`, `prescription(appointment_id)` đã có.

## 3. Web (`features/patient`)

- `PatientRoutes`: `path="profile"` → `MedicalProfilePage`. `PatientLayout`: NavLink "Hồ sơ bệnh án" sau "Lịch sử khám" (AC-01).
- `api.ts`: `myProfile()`, `updateMyProfile(body)`, `summary()`; key `['patient','profile']`, `['patient','summary']`.
  Lưu xong invalidate `profile`, `records` (thẻ tóm tắt Lịch sử), `['me']` (tên trên UserMenu).
- `MedicalProfilePage`: card thông tin (xem ↔ sửa tại chỗ bằng `Form`, nút Cập nhật / Lưu / Hủy); mức hưởng hiển thị
  "Chờ quầy xác nhận" khi null mà có số thẻ; nhãn "Hết hạn". Lỗi 409 gán vào field (`phone` / `nationalId`) từ `code`.
- Khối "Tổng hợp bệnh án": `Tabs` 3 tab (AC-14…AC-20); bảng AntD `Table` không phân trang (GĐ-04); cột liên kết
  `/me/records/:id`.
- `shared/ui/TrendChart.tsx`: props `points: {date, value, flag?}[]`, `refLow?`, `refHigh?`, `series?` (cho huyết áp 2 đường),
  `unit`, `label`. SVG responsive (viewBox), trục ngày, vùng tham chiếu tô `--ms-*` nhạt, điểm Cao/Thấp màu cảnh báo,
  `role="img"` + `aria-label`; bảng số liệu đi kèm là nguồn cho trình đọc màn hình (AC-22). Chỉ vẽ khi ≥ 2 điểm số (AC-18).
- `HistoryPage` thẻ tóm tắt: thêm link "Cập nhật" → `/me/profile` (GĐ-07).

## 4. Dữ liệu mẫu — `V32__patient_medical_profile_mock.sql` (AC-23, AC-24, GĐ-08, GĐ-09)

- Tài khoản: tìm `users.phone = '0396777333'`; chưa có → tạo role PATIENT (email `patient.test@medischedule.local`,
  họ tên "Bệnh nhân Test"); có rồi → giữ. Luôn đặt `password_hash` = bcrypt của `12345678` (hash sinh sẵn, dán literal —
  DB không có pgcrypto).
- Hồ sơ: dùng hồ sơ `owner_user_id` của tài khoản; chưa có → tạo (`BN%06d`).
- Lượt khám: 5 lượt DONE ở ≥ 3 chuyên khoa, ngày lùi theo `CURRENT_DATE` (−300, −200, −120, −60, −20 ngày), bệnh án đã ký,
  sinh hiệu đủ ở 4 lượt; xét nghiệm "Đường huyết"/"HbA1c" (hoặc dịch vụ xét nghiệm có sẵn) ở 3 lượt, có lần HIGH; đơn thuốc
  ở 3 lượt (một DISPENSED có dòng thay thế); thêm 1 lượt DONE bệnh án chưa ký. Idempotent: mỗi lượt có `booking_code` cố định
  (`MOCKMP01`…) và chèn `WHERE NOT EXISTS` theo booking_code. Bác sĩ / ca / dịch vụ / thuốc lấy theo bản ghi có sẵn (theo
  cách V24 làm).

## 5. Phân quyền

| Vai trò | Được | Không được |
|---|---|---|
| PATIENT | Xem/sửa hồ sơ của chính tài khoản (không truyền id); xem tổng hợp bệnh án đã ký của hồ sơ mình | Sửa `bhytRate`, `patientCode`, hồ sơ khác; thấy bệnh án chưa ký |
| Nhân viên | Không đổi: đọc hồ sơ qua luồng hiện có, thấy giá trị bệnh nhân tự khai (AC-10) | — |

## 6. Rủi ro / biên

| Tình huống | Xử lý |
|---|---|
| Đổi SĐT trùng tài khoản khác | 409, rollback cả transaction (D1) |
| Đổi SĐT khi đang đăng nhập | JWT mang id/email/role, không mang SĐT → phiên hiện tại vẫn dùng được; lần sau đăng nhập bằng SĐT mới |
| Hai tab cùng sửa | Ghi đè sau thắng (GĐ-02, không nhật ký) |
| `result_values` / `vital_signs` JSON lỗi | Parse an toàn như `toLab` / `vitals()` hiện có: bỏ qua giá trị lỗi |
| Admin sửa tài khoản bệnh nhân (`AuthService.updateUser`) không đồng bộ ngược hồ sơ | Có sẵn từ trước, ngoài phạm vi; ghi nhận |
