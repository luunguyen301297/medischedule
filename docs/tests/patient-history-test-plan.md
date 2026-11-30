# TEST PLAN (kịch bản — bước 1/2): Khu bệnh nhân — Lịch hẹn của tôi, Lịch sử khám, Hồ sơ khám bệnh (`patient-history`)

- **Trạng thái:** Kịch bản duyệt bởi phiên task (30/11/2026) — diff `main...feat/patient-history` (b99ac30 + commit vá hạn hủy). Chưa có diff — tên lớp/method test dưới đây là dự kiến;
  khi nhận "DUYỆT" kèm diff, QA đối chiếu test dev đã viết: AC nào dev đã có test cùng hành vi thì bảng 2b trỏ sang test
  dev, test QA chỉ bổ sung nhánh còn thiếu và viết vào **cùng lớp test của dev** (không tạo lớp "bản QA").
- **Nguồn:** BA spec `docs/tasks/patient-history-ba-spec.md` (AC-01…AC-38, §4 hồi quy) · design
  `docs/design/patient-history-tech-design.md` · TL review `docs/reviews/design-review-patient-history.md` (action item 2, 3, 4, 6).
- **Reviewer:** QA Engineer (session ph-qa)

## 0. Phạm vi & chiến lược

Chỉ test chức năng mới và chỗ bị diff chạm (qa-process.md "Phạm vi test"):

| Vùng | Lý do vào phạm vi |
|---|---|
| `booking`: `PatientAppointmentController`, `AppointmentService.myAppointments / cancelByPatient / rowForRecord / bookedCodeOn`, `Draft`/`place` (`bookedByUserId`), `cancel` (lễ tân, thêm `cancelledAt`), `AppointmentRepository.findMyRows / findBookedCodeOn` | Mới + đổi |
| `emr`: `PatientRecordController`, `EmrService.history / detail`, file kết quả, `MedicalRecordRepository`, `LabOrderRepository` | Mới |
| `pharmacy`: `PrescriptionService.forAppointment` | Mới |
| `patient`: `PatientService.isOwnedBy / requireOwned`, `PatientSelfController` (`/api/patient/profiles`) | Mới |
| Migration `V23` (2 cột + index), `V24` (dữ liệu mẫu) | Schema + dữ liệu |
| Web `features/patient/*`, `router.tsx`, `guards.tsx`, `LoginPage`, `UserMenu`, `LandingLayout` | Chỉ quan sát được qua UI → Thủ công + bước Chạy thật |
| Hồi quy (spec §4): đặt lịch web 3 kênh, hủy của lễ tân (vẫn cho CHECKED_IN, không hạn giờ, nay ghi `cancelled_at`), `/admin/bookings` (`GET /api/reception/appointments`), hàng đợi, yêu cầu đặt bác sĩ (`createFromDoctorRequest` đổi `Draft`) | `Draft`/`place`/`cancel` dùng chung |

Ngoài phạm vi: `clinic`, `schedule`, `auth` service (không đổi theo design), đổi lịch, PDF/In, sửa hồ sơ, mobile.

**Tầng test**

| Tầng | Dùng cho | Ghi chú |
|---|---|---|
| Unit (Mockito, `Clock` cố định) | Hạn hủy (biên phút), thứ tự kiểm `cancelByPatient`, `hasRecord`/`owned`, `flag` HIGH/LOW/NORMAL/null, parse JSON sinh hiệu/chỉ số hỏng, thuốc thay thế, DRAFT → không đơn, `canBookFollowUp` | Không nạp app |
| Integration (`@SpringBootTest` + `MockMvc`, **không** `@Transactional` trên lớp, DB `qa_patient_history`) | Mọi endpoint mới qua HTTP, phân quyền 401/403/404, phạm vi tài khoản, race với lễ tân, migration V23/V24, hồi quy lễ tân/đặt lịch web | Đăng nhập thật qua `/api/auth/login` |
| Thủ công (Chạy thật trên `:5175` + backend dev) | Điều hướng, menu, tab, bộ chọn, lọc client, trạng thái trống, nhóm theo năm, mobile 360px, mở blob file | Web chưa có runner test (`web/package.json` không có vitest/jest) → logic lọc/chia tab client chỉ kiểm được thủ công; `npm run typecheck` bắt buộc |

**Luồng dữ liệu cho integration (cổng mục 5):**

- Lịch hẹn: tài khoản test đăng nhập → **đặt qua `POST /api/bookings`** (cho mình / cho người khác) và lễ tân đặt hộ
  qua `POST /api/reception/appointments`, check-in qua `/check-in` → rồi mới `GET /api/patient/appointments` và
  `POST .../cancel`. Không chèn `appointment` bằng SQL ngay trước lệnh gọi, trừ trạng thái không có API (DONE, NO_SHOW cũ
  > 24 tháng) — ghi rõ trong test.
- Hồ sơ khám: chưa có API bác sĩ ký bệnh án → dùng **dữ liệu V24** (tài khoản mẫu đăng nhập qua HTTP), đúng luồng dev/QA
  thật; ca biên không có trong V24 (đơn DRAFT, thay thế PENDING, lab ORDERED/CANCELLED, JSON hỏng, tái khám đã qua…) dựng
  bằng SQL trên lịch của tài khoản test riêng, dọn ở `@AfterEach`. Gọi chi tiết qua HTTP (không `@Transactional`) để
  lộ `LazyInitializationException` của `prescription.items → drug / substituteDrug` nếu fetch join thiếu.
- File kết quả: `StorageService` dùng `@MockitoBean` trong lớp integration của emr (MinIO không bắt buộc chạy khi test);
  key mẫu V24 không tồn tại → kiểm 404 `FILE_NOT_FOUND` bằng MinIO thật ở bước Chạy thật.
- Hạn hủy ở integration: chỉnh `system_setting booking.cancel_before_hours` (lớn để chặn / xóa dòng để kiểm mặc định 2),
  khôi phục ở `@AfterEach`. `SystemSettingService` không cache (đã đọc code) nên đổi DB có hiệu lực ngay.

## 1. Test cases

Ký hiệu tầng: **U** Unit · **I** Integration (HTTP) · **M** Thủ công. Tài khoản: **A** = bệnh nhân test chính (SELF +
CHILD), **B** = bệnh nhân test khác, **S** = tài khoản mẫu V24, `letan`/`bacsi`/`admin`/`duocsi` = tài khoản nhân viên seed.

### 1.1 Vào khu bệnh nhân (AC-01 … AC-03)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-01 | M | Đăng nhập S → trang sau đăng nhập; mở menu tài khoản | Có "Lịch hẹn của tôi" (→ `/me/appointments`) và "Lịch sử khám" (→ `/me/history`). Trong `/me/*` thanh điều hướng chỉ có "Lịch hẹn", "Lịch sử khám"; mở `/me` → vào "Lịch hẹn". Đăng nhập `letan` → menu **không** có 2 mục này |
| TC-02 | M | Chưa đăng nhập, mở `/me/history` → đăng nhập S | Chuyển `/login`; đăng nhập xong về đúng `/me/history`. Biên: mở `/me/records/<id>?x=1` → về đúng path + query. Mở `/login` với state `from` = `//evil.com` hoặc `/admin` (sửa qua history) → không chuyển ra ngoài/không vào `from` lạ, theo logic cũ |
| TC-03 | I | Không token gọi 6 endpoint `/api/patient/**` | 401 cả 6 |
| TC-04 | I | Token `admin`, `bacsi`, `letan`, `duocsi` gọi 6 endpoint `/api/patient/**` | 403 cả 6 × 4 vai trò; không thay đổi dữ liệu (lịch vẫn BOOKED sau POST cancel 403) |
| TC-05 | M | Đăng nhập `letan` mở `/me/appointments` | Bị đưa về `/` (không render trang bệnh nhân) |

### 1.2 Danh sách lịch hẹn (AC-04 … AC-14)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-06 | I | A đặt web cho mình + cho CHILD (hồ sơ có `owner_user_id` = A) + cho người ngoài (SĐT khác); `letan` đặt hộ cho hồ sơ SELF của A; `letan` nhận vãng lai cho CHILD của A; B đặt web cho mình; `letan` đặt cho người có cùng SĐT với người A đặt hộ nhưng A không đặt → A `GET /api/patient/appointments` | Có đủ 5 lịch của A (kể cả lễ tân đặt hộ, vãng lai); **không** có lịch của B, không có lịch lễ tân đặt cho người ngoài (không `booked_by_user_id` = A) |
| TC-07 | I | Như TC-06, đọc `people[]` | SELF đứng đầu, rồi CHILD; người ngoài tài khoản có `relation = BOOKED_FOR`; hồ sơ của A chưa có lịch vẫn có trong `people`; hồ sơ `merged_into IS NOT NULL` không có |
| TC-08 | I | Người vừa là hồ sơ của A vừa có lịch `booked_by_user_id` = A (A đặt "cho người khác" trùng tên + SĐT CHILD → dùng lại hồ sơ CHILD) | Dòng lịch có `relation = CHILD` (không phải BOOKED_FOR), không bị lặp trong `people` |
| TC-09 | M | A ở trang Lịch hẹn, chọn từng người trong bộ chọn | Mặc định "Tất cả hồ sơ"; SELF đầu, nhãn Bản thân/Con/Bố mẹ/Khác/"Đặt hộ"; chọn một người chỉ còn lịch người đó, số trên tab cập nhật |
| TC-10 | I | A có lịch DONE và NO_SHOW cách đây 25 tháng và 23 tháng, một BOOKED cũ (`visit_date` quá khứ, status BOOKED — như lịch mẫu V24 để lâu) (SQL — không có API tạo DONE cũ) | Trả lịch 23 tháng, **không** trả lịch 25 tháng; lịch BOOKED/CHECKED_IN/IN_PROGRESS trả bất kể ngày |
| TC-11 | M | S mở Lịch hẹn | 3 tab có số lượng: Sắp tới (Đã đặt/Đã check-in/Đang khám) tăng dần theo ngày + giờ, thẻ đầu nổi bật; Đã qua (Đã khám/Vắng mặt) và Đã hủy giảm dần |
| TC-12 | I | A đặt web đích danh bác sĩ có phụ phí, có triệu chứng → GET | Dòng có `visitDate`, `workShiftName/Start/End`, `startAt`, `doctorName`, `designated = true`, `designationFee > 0`, `specialtyName`, `roomName`, `bookingCode`, `status = BOOKED`, `symptoms`, `channel = WEB`, `createdAt`, `patientName`, `relation` |
| TC-13 | M | Xem thẻ lịch TC-12 và thẻ lịch không phụ phí, không triệu chứng | Hiện thứ/ngày/tháng, buổi, giờ, bác sĩ + "chỉ định", chuyên khoa, phòng, mã lịch, trạng thái, người khám + quan hệ, phụ phí, triệu chứng, kênh + ngày đặt; thẻ không phụ phí/không triệu chứng thì ẩn 2 dòng đó |
| TC-14 | I | A đặt web không chọn bác sĩ (chọn chuyên khoa) → GET | `doctorName = null`, `startAt = null`, `roomName` null, `specialtyName` có |
| TC-15 | M | Xem thẻ lịch TC-14 | Chỗ giờ + bác sĩ thay bằng "Chưa xếp bác sĩ, phòng khám xếp khi bạn check-in tại quầy"; vẫn hiện chuyên khoa |
| TC-16 | I | `letan` check-in lịch hôm nay của A (`/check-in`) → A GET | Dòng có `status = CHECKED_IN`, `queueNumber`, `checkedInAt`; `cancellable = false` |
| TC-17 | U | `myAppointments`: dòng `owned = true` + `has_record = true`; `owned = false` (BOOKED_FOR) + `has_record = true`; `owned` + không bệnh án | `hasRecord` = true / **false** / false |
| TC-18 | I | S GET danh sách (V24) | Lượt DONE đã ký → `hasRecord = true`; DONE chưa ký → false; NO_SHOW → false; lịch BOOKED_FOR (nếu có DONE) → false |
| TC-19 | M | S tab Đã qua: bấm "Xem hồ sơ khám" ở lượt DONE đã ký | Mở `/me/records/<appointmentId>` đúng lượt; lượt Vắng mặt, chưa ký không có nút |
| TC-20 | I | A hủy lịch qua `/api/patient/.../cancel` và `letan` hủy lịch khác qua `/api/reception/.../cancel` → A GET | Cả hai: `status = CANCELLED`, `cancelReason`, `cancelledAt` ≠ null (≈ now) |
| TC-21 | M | Tab Đã hủy | Mỗi dòng hiện lý do + ngày hủy; lịch hủy trước V23 (`cancelled_at` NULL) không hiện ngày, không lỗi |
| TC-22 | I | Tài khoản bệnh nhân mới chưa có SĐT/hồ sơ GET danh sách | 200, `people = []`, `items = []` |
| TC-23 | M | Tài khoản mới mở Lịch hẹn; S chọn tab rỗng (vd. lọc hồ sơ CHILD không có lịch hủy) | Thông báo trống + nút "Đặt lịch khám" → `/#dat-lich`, trang chủ cuộn tới form đặt lịch |
| TC-24 | I | A `POST /api/bookings` thành công → `GET /api/patient/appointments` | Lịch mới có trong `items`, `status = BOOKED` |
| TC-25 | M | Trang Lịch hẹn → "Đặt lịch mới" → đặt thành công → quay lại `/me/appointments` | Mở form đặt lịch hiện có (cuộn tới `#dat-lich`); lịch mới hiện ở tab Sắp tới không cần F5 |
| TC-26 | I | A đặt web cho mình, cho người khác; khách (`/api/public/bookings`); `letan` đặt; `letan` walk-in; xếp lịch từ `doctor_request` → đọc `booked_by_user_id` bằng SQL | Cho mình và cho người khác = id A (D1); khách, lễ tân, walk-in, doctor request = NULL |
| TC-27 | I | Lịch đặt cho người khác có `booked_by_user_id` NULL (giả lập lịch trước V23 bằng SQL update) → A GET | Không hiện (GĐ-02) |

### 1.3 Hủy lịch (AC-15 … AC-20)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-28 | I | A đặt web 2 lịch BOOKED cho cùng SĐT (đạt trần lịch chờ) ngày mai, lần 3 bị 409 → A hủy lịch 1 với lý do "Bận việc đột xuất" | 200, trả `MyAppointment` `CANCELLED` + `cancelReason` + `cancelledAt`; DB đúng; slot giờ của lịch 1 trống lại (đặt lại đúng slot đó thành công / grid slots không còn `taken`); đặt lần 3 giờ thành công (số lịch chờ giảm 1) |
| TC-29 | U | `cancelByPatient` với `Clock` cố định, `cancel_before_hours = 2`: (a) now = mốc − 2h đúng phút (deadline) | (a) Cho hủy |
| TC-30 | U | (b) now = deadline + 1 phút; (c) lịch chưa xếp giờ: mốc = `visit_date` + `work_shift.start_time` (Asia/Ho_Chi_Minh), thử deadline đúng và +1 phút; (d) không có dòng setting → mặc định 2; (e) setting = 4 | (b) 409 `CANCEL_TOO_LATE`, message chứa "trước giờ hẹn 2 giờ"; (c) cho / chặn đúng theo đầu buổi; (d) như 2; (e) chặn khi còn 3h59 |
| TC-31 | U | `myAppointments` và `cancelByPatient` cùng một mốc thời gian | `cancellable`/`cancelDeadline` của danh sách khớp kết quả hủy (cùng một hàm tính, TL item 3): `cancellable = true` ⇔ hủy không bị `CANCEL_TOO_LATE` |
| TC-32 | I | Đặt `booking.cancel_before_hours = 500` → A hủy lịch ngày mai; GET danh sách | 409 `CANCEL_TOO_LATE`, message "Chỉ hủy được trước giờ hẹn 500 giờ. Vui lòng gọi phòng khám."; dòng có `cancellable = false`, `cancelDeadline` đúng; lịch vẫn BOOKED |
| TC-33 | M | Lịch BOOKED quá hạn hủy (dùng setting lớn trên DB dev hoặc lịch hôm nay sát giờ) | Nút "Hủy lịch" bị khóa + dòng "Chỉ hủy được trước giờ hẹn N giờ. Vui lòng gọi phòng khám." |
| TC-34 | U | `cancelByPatient` trên CHECKED_IN, IN_PROGRESS, DONE, NO_SHOW, CANCELLED (thuộc tài khoản) | 409 `NOT_CANCELLABLE` "Lịch đã thay đổi trạng thái…"; không set gì |
| TC-35 | I | A gọi hủy: lịch CHECKED_IN (lễ tân check-in qua HTTP), lịch đã hủy, lịch DONE/NO_SHOW của S (dữ liệu V24, đăng nhập S) | 409 `NOT_CANCELLABLE` |
| TC-36 | M | Thẻ lịch Đã check-in / Đang khám / Đã qua / Đã hủy | Không có nút "Hủy lịch" |
| TC-37 | U | Thứ tự kiểm: lịch của tài khoản khác ở trạng thái CHECKED_IN và quá hạn; id không tồn tại | Cả hai 404 `APPOINTMENT_NOT_FOUND` (phạm vi trước trạng thái/hạn giờ — TL item 4); `lockById` được gọi trước kiểm |
| TC-38 | I | B hủy lịch BOOKED của A; B hủy lịch CHECKED_IN của A; B hủy id không tồn tại | Cả 3: 404 cùng `code` + `message` (không phân biệt được); lịch A không đổi |
| TC-39 | I | A hủy lịch BOOKED_FOR (A đặt cho người ngoài tài khoản) | 200 `CANCELLED` (US-02, GĐ-03) |
| TC-40 | I | A hủy lịch do `letan` đặt hộ cho hồ sơ SELF của A | 200 `CANCELLED` (GĐ-03) |
| TC-41 | I | Body `{reason: ""}`, `{reason: "   "}`, thiếu `reason`, 201 ký tự; 200 ký tự | 400 có `fields.reason` cho 4 ca đầu, lịch vẫn BOOKED; 200 ký tự → 200 |
| TC-42 | M | Hộp hủy: 4 lý do gợi ý ("Bận việc đột xuất", "Đã khỏi bệnh", "Muốn đổi ngày khác", "Khác"); chọn "Khác" để trống → xác nhận; nhập > 200 ký tự | Báo "Nhập lý do hủy", không gửi request; ô nhập dừng ở 200 ký tự |
| TC-43 | I | A lấy danh sách (lịch BOOKED, `cancellable = true`) → `letan` check-in lịch đó → A hủy; tương tự `letan` hủy trước → A hủy | 409 `NOT_CANCELLABLE`, message "Lịch đã thay đổi trạng thái…"; trạng thái giữ CHECKED_IN / CANCELLED (lý do của lễ tân không bị ghi đè) |
| TC-44 | I | Race: 2 luồng đồng thời (`CountDownLatch`) — A hủy và `letan` check-in cùng một lịch; lặp 5 lần | Đúng một bên thành công; bên kia 409; trạng thái cuối nhất quán (CANCELLED không có `queueNumber`, hoặc CHECKED_IN không có `cancelledAt`) — kiểm `lockById` PESSIMISTIC_WRITE |
| TC-45 | M | Mở hộp hủy, ở tab khác dùng `letan` check-in lịch đó, quay lại xác nhận | Thông báo lỗi "Lịch đã thay đổi trạng thái…", danh sách tải lại, thẻ chuyển "Đã check-in" |

### 1.4 Lịch sử khám (AC-21 … AC-26)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-46 | I | S `GET /api/patient/records` (không `patientId`) | Hồ sơ SELF; `visits` chỉ gồm 3 lượt DONE đã ký, sắp `visitDate` giảm dần; mỗi lượt có `appointmentId, visitDate, workShiftName, doctorName, specialtyId, specialtyName, icd10Code, diagnosis, labCount, rxItemCount, rxStatus, followUpDate` |
| TC-47 | I | Lượt có 2 lab DONE + 1 lab CANCELLED (thêm SQL), lượt có đơn DRAFT, lượt có đơn SIGNED 2 dòng | `labCount = 2` (không tính CANCELLED); lượt đơn DRAFT: `rxItemCount = 0`/`rxStatus = null`; lượt SIGNED: `rxItemCount = 2`, `rxStatus = SIGNED` |
| TC-48 | M | S mở Lịch sử khám | Nhóm theo năm, năm mới trước; mỗi lượt: ngày, buổi, bác sĩ, chuyên khoa, chẩn đoán + ICD-10, số cận lâm sàng, số loại thuốc + trạng thái đơn, ngày tái khám; nút "Xem hồ sơ" |
| TC-49 | I | S gọi `?patientId=<CHILD của S>`; `?patientId=<hồ sơ BOOKED_FOR S đã đặt hộ>`; `?patientId=<SELF của A>`; `?patientId=999999999` | CHILD → 200 hồ sơ CHILD; 3 ca còn lại → 404 `PATIENT_NOT_FOUND`, cùng message |
| TC-50 | I | `GET /api/patient/profiles` bằng S và A | Chỉ hồ sơ `owner_user_id` = mình, SELF đầu; không có BOOKED_FOR; không có hồ sơ đã gộp |
| TC-51 | I | Tài khoản có CHILD nhưng không có SELF gọi `/records` không `patientId`; tài khoản không có hồ sơ | Hồ sơ đầu tiên; `profile = null`, `visits = []` (200) |
| TC-52 | M | Bộ chọn hồ sơ ở Lịch sử khám | Mặc định hồ sơ bản thân; không có "Tất cả"; không có người được đặt hộ |
| TC-53 | M | S lọc chuyên khoa, lọc năm, lọc cả hai | Chỉ còn lượt khớp; option chuyên khoa/năm chỉ gồm giá trị có trong lịch sử hồ sơ đang chọn; đổi hồ sơ thì option dựng lại |
| TC-54 | I | Lượt DONE chưa ký của S (V24) không có trong `visits`; `UPDATE medical_record SET signed_at = now()` → gọi lại; lượt DONE không có `medical_record` | Lượt chưa ký không có → sau ký thì có; lượt không có bệnh án không có. Khôi phục `signed_at` ở `@AfterEach` |
| TC-55 | I | CHILD của S không có lượt đủ điều kiện | `visits = []`, `visitCount = 0`, `lastVisitDate = null` |
| TC-56 | M | Mở lịch sử CHILD | "Chưa có lần khám nào" + nút "Đặt lịch khám" → `/#dat-lich` |
| TC-57 | I | S `/records`: đọc `profile` | Họ tên, mã BN, quan hệ, ngày sinh, giới tính, số BHYT + mức hưởng + hạn dùng, dị ứng, `visitCount = 3`, `lastVisitDate` = lượt mới nhất; đặt `bhyt_valid_to` = hôm qua → `bhytExpired = true`; = hôm nay → false |
| TC-58 | M | Khung tóm tắt S và CHILD (thiếu BHYT/dị ứng) | Dị ứng nổi bật; BHYT hết hạn có "Đã hết hạn"; trường trống ghi "Chưa cập nhật" |

### 1.5 Hồ sơ một lượt khám (AC-27 … AC-36)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-59 | I | S `GET /api/patient/records/{id}` lượt có xét nghiệm (V24), gọi không `@Transactional` | 200, có `signedAt`, `appointment` (ngày, buổi, STT, bác sĩ, chuyên khoa, phòng, mã lịch), `patient` (tên, mã, ngày sinh, giới tính, BHYT, dị ứng), `vitals`, `symptoms`, `icd10Code`, `diagnosis`, `labOrders[]`, `prescription`, `advice`, `followUp` |
| TC-60 | M | Mở hồ sơ khám lượt TC-59 | Thứ tự: nhãn "Bác sĩ đã ký" + thời điểm → thông tin lượt khám → sinh hiệu → triệu chứng → chẩn đoán + ICD-10 → cận lâm sàng → đơn thuốc → lời dặn → hẹn tái khám |
| TC-61 | U | Parse `vital_signs`: đủ 5 chỉ số; chỉ có `bp` và `pulse`; `{}`; NULL; JSON hỏng (`"{bp:"`) | Field thiếu = null; JSON hỏng → `vitals` rỗng, không ném lỗi (log warn) |
| TC-62 | I | Lượt không đo sinh hiệu, không lab, đơn DRAFT, không lời dặn, không tái khám (SQL trên lịch của A); lượt có `vital_signs` hỏng | 200 (không 500); `vitals` rỗng/null từng field, `labOrders = []`, `prescription = null`, `advice = null`, `followUp.date = null` |
| TC-63 | M | Mở hồ sơ TC-62 | Mục sinh hiệu chỉ hiện chỉ số có giá trị (không có thì không hiện ô trống); các mục khác hiện "Không có …" thay vì ẩn |
| TC-64 | U | `flag` của chỉ số: value 7.5 ref 4–6 → HIGH; 3 → LOW; 5 → NORMAL; đúng biên 4 và 6 → NORMAL; chỉ có `refHigh` (value > refHigh) → HIGH; không ref → null; value `"Âm tính"` → null; `result_values` JSON hỏng → `values = []` | Như cột trái |
| TC-65 | I | Lượt có lab DONE (V24) | Mỗi lab: tên dịch vụ (join `service.name`), `resultAt`, `conclusion`, `values[]` (code, value, unit, refLow, refHigh, flag) có ít nhất một `HIGH`/`LOW`; `hasFile` thay cho key (JSON không chứa `resultFileKey`) |
| TC-66 | M | Bảng chỉ số | Cột đánh giá ghi chữ "Cao" / "Thấp" / "Bình thường" (không chỉ màu); chỉ số không ref để trống |
| TC-67 | I | Thêm lab ORDERED và lab CANCELLED vào một lượt đã ký | ORDERED có trong `labOrders` với status ORDERED, không kết quả; CANCELLED không có |
| TC-68 | M | Lab ORDERED | Tên dịch vụ + "Chờ kết quả" |
| TC-69 | I | `GET .../lab-orders/{labId}/file` bằng S, `StorageService` mock trả PNG; trả PDF | 200, body đúng bytes, `Content-Type` image/png / application/pdf, `Content-Disposition: inline`, `Cache-Control` chứa `private` và `no-store`, `X-Content-Type-Options: nosniff` |
| TC-70 | I | Storage trả `text/html`, `image/svg+xml` | 200 với `Content-Type: application/octet-stream`, `Content-Disposition: attachment`, có `nosniff` (TL item 2) |
| TC-71 | I | Gọi file: không token; token A (không sở hữu); `labId` thuộc lượt khác của S; lab không có `result_file_key`; storage báo không có object; lượt chưa ký | 401; 404 `RECORD_NOT_FOUND`; 404; 404 `FILE_NOT_FOUND`; 404 `FILE_NOT_FOUND`; 404 `RECORD_NOT_FOUND` |
| TC-72 | M | Bấm "Xem ảnh kết quả" (MinIO dev có object PNG — upload thủ công qua console :9011 nếu V24 key không tồn tại) ; với key V24 không tồn tại | PNG mở tab mới dạng `blob:`; key không tồn tại → thông báo lỗi tiếng Việt, không trang trắng; copy URL blob sang trình duyệt khác/không đăng nhập → không mở được |
| TC-73 | U | `PrescriptionService.forAppointment`: dòng thay thế APPROVED, PENDING, REJECTED, không thay thế; đơn DISPENSED có `dispensedAt`; đơn SIGNED; đơn DRAFT; không có đơn | APPROVED → tên thuốc thay thế + `substituted = true`; PENDING/REJECTED/không → thuốc gốc, `substituted = false`; DISPENSED/SIGNED có status + ngày phát; DRAFT và không đơn → `Optional.empty()` |
| TC-74 | I | S lượt đơn DISPENSED có dòng thay thế APPROVED (V24) | `prescription.status = DISPENSED`, `dispensedAt`, `nationalCode` (nếu có), mỗi dòng: tên + hàm lượng, `activeIngredient`, dạng (`drug.unit`), cách dùng, số ngày, số lượng + đơn vị; dòng APPROVED mang tên thuốc thay thế, `substituted = true` |
| TC-75 | M | Mục đơn thuốc | "Đã phát thuốc" + ngày phát / "Đã kê"; dòng thay thế có ghi chú "thay thế" |
| TC-76 | I | Lượt có đơn DRAFT | `prescription = null`; trong lịch sử `rxItemCount = 0` (cùng TC-47) |
| TC-77 | I | Tái khám: (a) `follow_up_date` = ngày có lịch BOOKED cùng hồ sơ (A đặt web) ; (b) không lịch, ngày tương lai; (c) ngày đã qua; (d) ngày đó chỉ có lịch CANCELLED; (e) ngày đó có lịch BOOKED của hồ sơ khác trong tài khoản | (a) `bookingCode` = mã lịch, `canBook = false`; (b) `bookingCode = null`, `canBook = true`; (c) `canBook = false`; (d) như (b); (e) như (b) |
| TC-78 | M | Mục hẹn tái khám (a) và (b) | (a) hiện mã lịch, bấm → `/me/appointments`; (b) nút "Đặt lịch tái khám" → `/#dat-lich` |
| TC-79 | I | `GET /records/{id}`: lượt của A gọi bằng B; lượt DONE chưa ký của S; id không tồn tại; lượt có bệnh án đã ký của người A đặt hộ (BOOKED_FOR, hồ sơ không thuộc A) gọi bằng A; lịch BOOKED không có bệnh án | Tất cả 404 `RECORD_NOT_FOUND` "Không tìm thấy hồ sơ khám", cùng body |
| TC-80 | M | Mở `/me/records/999999` | Trang báo "Không tìm thấy hồ sơ khám" + lối về Lịch sử khám, không trang trắng |
| TC-81 | M | Trang hồ sơ khám, trang lịch sử | Không có nút sửa, Tải PDF, In, Cập nhật hồ sơ, Đổi lịch (GĐ-06/07/09) |
| TC-82 | I | `PUT`/`POST`/`DELETE /api/patient/records/{id}` bằng S | 405 hoặc 404 — không có endpoint ghi |

### 1.6 Chung (AC-37, AC-38)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-83 | M | `resize_window` 360×800, xem 3 trang của S | Một cột; bảng xét nghiệm, đơn thuốc cuộn ngang trong khung riêng (trang không cuộn ngang); nút cao ≥ 44px (đo `getBoundingClientRect`) |
| TC-84 | I | Sau Flyway trên `qa_patient_history`: đếm dữ liệu tài khoản mẫu V24 | Tài khoản role PATIENT, email `@example.com`; 1 SELF + ≥ 1 CHILD; ≥ 3 lượt DONE có `signed_at` (≥ 1 có lab DONE có chỉ số vượt khoảng, ≥ 1 lab có `result_file_key`, ≥ 1 không lab, ≥ 1 đơn có dòng thay thế APPROVED, ≥ 1 không đơn hoặc đơn SIGNED); 1 DONE chưa ký; 1 NO_SHOW; 1 CANCELLED có `cancel_reason` + `cancelled_at`; 2 BOOKED `visit_date ≥` ngày chạy migration (1 không bác sĩ, 1 có `booked_by_user_id` cho người ngoài); V24 không tạo user vai trò khác PATIENT |
| TC-85 | I | Chạy lại nội dung `V24__patient_history_mock.sql` lần 2 bằng `JdbcTemplate`/`ScriptUtils` trên `qa_patient_history` | Không lỗi; số dòng users/patient/appointment/medical_record/lab_order/prescription/prescription_item của tài khoản mẫu không đổi |
| TC-86 | I | V23: cột `appointment.booked_by_user_id` (FK `users`), `cancelled_at timestamptz`, index `idx_appointment_booked_by` partial tồn tại (`information_schema`/`pg_indexes`); Hibernate `validate` khởi động được | Đúng như design §1 |

### 1.7 Hồi quy (spec §4 + diff)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-87 | I | Chạy lại `WebBookingIntegrationTest` (khách, bản thân, người khác, giới hạn, rate limit, staff) | Xanh như trước; kèm TC-26 cho `booked_by_user_id` |
| TC-88 | U+I | Hủy của lễ tân: `ReceptionDeskServiceTest#cancelAllowsCheckedInPatientLeavingMidWaitButBlocksInProgress`, `AppointmentServiceTest#cancelOnlyBookedAppointments`, `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow`; thêm: lễ tân hủy lịch còn 10 phút tới giờ (dưới `cancel_before_hours`) | Vẫn cho CHECKED_IN, chặn IN_PROGRESS; **không** áp hạn giờ; nay ghi `cancelledAt` |
| TC-89 | I | `/admin/bookings` (`GET /api/reception/appointments`): `AppointmentIntegrationTest#receptionistBooksNewPatientThenSlotIsTakenAndListed`, `#unassignedBookingIsListedByShiftWithoutDoctor`; thêm: lịch bệnh nhân tự hủy hiện trong danh sách lễ tân với `CANCELLED` + lý do | Xanh; lễ tân thấy trạng thái mới (GĐ-05) |
| TC-90 | I | Hàng đợi: `ReceptionDeskIntegrationTest` (`/api/reception/queue`), `ReceptionDeskServiceTest#queueComputesServerWaitedMinutesAndWarningFlag` | Xanh; lịch bệnh nhân hủy không vào hàng đợi / không check-in được (`NOT_CHECKIN_ELIGIBLE`) |
| TC-91 | U+I | Giới hạn lịch chờ & ô giờ: `AppointmentIntegrationTest#thirdPendingForPhoneIsRejected`, `AppointmentServiceTest#tooManyPendingForPhoneIsRejected`, `#slotGridForPlannedShiftHidesPastAndMarksTaken` | Xanh (TC-28 kiểm phần bệnh nhân hủy) |
| TC-92 | U+I | `Draft` đổi: `DoctorRequestIntegrationTest`, `DoctorRequestServiceTest`, `AppointmentServiceTest` (`createWith*`, `guest*`, `patient*`, `unassigned*`) | Xanh; `createFromDoctorRequest`/walk-in/staff có `bookedByUserId = null` |
| TC-93 | U | `PatientServiceTest` (có sẵn) + `isOwnedBy`/`requireOwned`: hồ sơ của mình; của tài khoản khác; `owner_user_id` NULL (hồ sơ khách); id không tồn tại | true / false / false / false; `requireOwned` ném 404 `PATIENT_NOT_FOUND` cho 3 ca sau |
| TC-94 | M | Đăng nhập `letan`, `admin`, `bacsi` không có `from`; bệnh nhân không có `from` | Về trang như trước thay đổi `LoginPage` |
| TC-95 | M | Trang chủ (không hash) và `/#dat-lich` | Không hash: không tự cuộn; có hash: cuộn tới form; widget đặt lịch hoạt động như trước |
| TC-96 | — | `npm run typecheck` trong `web/` | exit 0 |

## 2. Bảng ánh xạ AC → tầng test (38/38 AC)

Tên lớp dự kiến — đổi theo lớp test của dev khi có diff: **PAI** = `booking/PatientAppointmentIntegrationTest`,
**PRI** = `emr/PatientRecordIntegrationTest`, **AST** = `booking/service/AppointmentServiceTest`, **EST** =
`emr/service/EmrServiceTest`, **PST** = `pharmacy/service/PrescriptionServiceTest`, **PaST** = `patient/service/PatientServiceTest`.

| AC | Tầng test | File spec (dự kiến) | TC |
|---|---|---|---|
| AC-01 | Thủ công | Chạy thật — steps TC-01 | TC-01 |
| AC-02 | Integration + Thủ công | PAI/PRI `anonymousGets401OnAllPatientEndpoints`; UI redirect + `from` | TC-02, TC-03 |
| AC-03 | Integration + Thủ công | PAI `staffRolesGet403OnAllPatientEndpoints` (6 endpoint × 4 vai trò) | TC-04, TC-05 |
| AC-04 | Integration | PAI `listsOwnedProfilesAndBookedForButNotOtherAccounts`, `listWindowIs24MonthsForPastButAllUpcoming` | TC-06, TC-10 |
| AC-05 | Integration + Thủ công | PAI `peopleSelfFirstWithBookedForAndNoDuplicates` | TC-07, TC-08, TC-09 |
| AC-06 | Integration + Thủ công | PAI (status + 24 tháng, TC-10); chia tab/sắp xếp client → Chạy thật | TC-10, TC-11 |
| AC-07 | Integration + Thủ công | PAI `designatedWebBookingCarriesAllCardFields` | TC-12, TC-13 |
| AC-08 | Integration + Thủ công | PAI `unassignedBookingHasNoDoctorOrTime` | TC-14, TC-15 |
| AC-09 | Integration | PAI `checkedInShowsQueueNumberAndTime` | TC-16 |
| AC-10 | Unit + Integration + Thủ công | AST `hasRecordOnlyForOwnedSignedDone`; PRI `sampleAccountHasRecordFlags` | TC-17, TC-18, TC-19 |
| AC-11 | Integration + Thủ công | PAI `patientAndReceptionCancelBothSetCancelledAt` | TC-20, TC-21 |
| AC-12 | Integration + Thủ công | PAI `accountWithoutProfilesGetsEmptyLists` | TC-22, TC-23 |
| AC-13 | Integration + Thủ công | PAI `newWebBookingAppearsInMyAppointments` | TC-24, TC-25 |
| AC-14 | Integration | `WebBookingIntegrationTest` + PAI `bookedByUserIdOnlyForPatientWebBookings`, `legacyBookedForWithoutMarkIsHidden` | TC-26, TC-27 |
| AC-15 | Unit + Integration | AST `cancelByPatientAllowedExactlyAtDeadline`; PAI `cancelFreesSlotAndPendingLimit` | TC-28, TC-29 |
| AC-16 | Unit + Integration + Thủ công | AST `cancelByPatientDeadlineBoundaries` (+1 phút, chưa xếp giờ, setting thiếu, setting = 4), `listAndCancelShareDeadline`; PAI `cancelTooLateUsesSettingHours` | TC-30, TC-31, TC-32, TC-33 |
| AC-17 | Unit + Integration + Thủ công | AST `cancelByPatientRejectsNonBookedStatuses`; PAI `cancelRejectsCheckedInDoneNoShowCancelled` | TC-34, TC-35, TC-36 |
| AC-18 | Unit + Integration | AST `scopeIsCheckedBeforeStatusAndDeadline`; PAI `otherAccountGetsSame404AsMissing` | TC-37, TC-38 |
| AC-19 | Integration + Thủ công | PAI `cancelReasonValidation` | TC-41, TC-42 |
| AC-20 | Integration + Thủ công | PAI `receptionChangedStatusFirstGives409`, `concurrentPatientCancelAndCheckInOneWins` | TC-43, TC-44, TC-45 |
| AC-21 | Integration + Thủ công | PRI `historyListsOnlySignedDoneWithCounts` | TC-46, TC-47, TC-48 |
| AC-22 | Integration + Thủ công | PRI `historyDefaultsToSelfAndRejectsNotOwnedProfiles`, `profilesOnlyOwned`, `historyWithoutSelfOrProfiles` | TC-49, TC-50, TC-51, TC-52 |
| AC-23 | Thủ công (+ Integration cho dữ liệu lọc) | Lọc client-side (design §2.4); PRI TC-46 kiểm `specialtyId`, `visitDate` có trong từng lượt | TC-46, TC-53 |
| AC-24 | Integration | PRI `unsignedVisitAppearsOnlyAfterSigning` | TC-54 |
| AC-25 | Integration + Thủ công | PRI `profileWithoutVisitsReturnsEmpty` | TC-55, TC-56 |
| AC-26 | Integration + Thủ công | PRI `profileSummaryAndBhytExpired` | TC-57, TC-58 |
| AC-27 | Integration + Thủ công | PRI `detailOfSignedVisitHasAllSections` | TC-59, TC-60 |
| AC-28 | Unit + Integration + Thủ công | EST `vitalSignsParsingPartialAndBroken`; PRI `detailWithNothingRecordedIsNotError` | TC-61, TC-62, TC-63 |
| AC-29 | Unit + Integration + Thủ công | EST `labValueFlags`; PRI `labOrdersWithServiceNameAndFlags` | TC-64, TC-65, TC-66 |
| AC-30 | Integration + Thủ công | PRI `orderedLabShownCancelledHidden` | TC-67, TC-68 |
| AC-31 | Integration + Thủ công | PRI `labFileServedInlineOnlyForSafeTypes`, `labFileUnsafeTypeIsAttachment`, `labFileAccessRules` | TC-69, TC-70, TC-71, TC-72 |
| AC-32 | Unit + Integration + Thủ công | PST `substituteShownOnlyWhenApproved`; PRI `dispensedPrescriptionWithApprovedSubstitute` | TC-73, TC-74, TC-75 |
| AC-33 | Unit + Integration | PST `draftPrescriptionIsEmpty`; PRI `draftPrescriptionTreatedAsNone` | TC-73, TC-76 |
| AC-34 | Integration + Thủ công | PRI `followUpBookingCodeOrCanBook` | TC-77, TC-78 |
| AC-35 | Integration + Thủ công | PRI `recordNotFoundForOthersUnsignedMissingAndBookedFor` | TC-79, TC-80 |
| AC-36 | Integration + Thủ công | PRI `noWriteEndpointsOnRecords`; UI không nút sửa | TC-81, TC-82 |
| AC-37 | Thủ công | Chạy thật 360px — steps TC-83 | TC-83 |
| AC-38 | Integration | PRI `migrationV24SampleDataComplete`, `migrationV24IsIdempotent` | TC-84, TC-85 |

Thêm (không AC, design/TL): V23 schema TC-86; ownership `PatientService` TC-93; hồi quy TC-87…TC-96.

## 3. Lựa chọn test để chạy (bước 2)

Một lệnh cho mỗi tầng, chạy song song trong cùng lượt (qa-process.md "Tốc độ test"):

- **Unit:** `AppointmentServiceTest, ReceptionDeskServiceTest, DoctorRequestServiceTest, PatientServiceTest, EmrServiceTest, PrescriptionServiceTest` (+ lớp unit mới của dev nếu có).
- **Integration** (DB `qa_patient_history`): `PatientAppointmentIntegrationTest, PatientRecordIntegrationTest, WebBookingIntegrationTest, AppointmentIntegrationTest, ReceptionDeskIntegrationTest, DoctorRequestIntegrationTest` — 6 lớp < 8 nên chạy một process, không chia worker.
- Bỏ: `ClinicCatalog*`, `WorkScheduleServiceTest`, `AuthServiceTest`, `BookingRateLimiterTest`, `AvatarUrlValidationTest` (module không bị chạm theo design — xác nhận lại theo diff).
- Web: `npm run typecheck`. Danh sách cuối sẽ chốt lại theo diff khi nhận "DUYỆT".

## 4. Chạy thật (bắt buộc — diff đổi FE + endpoint)

Backend dev trên `localhost:5435/medischedule` (kiểm `DB_URL` trong `.env` trước khi chạy) + web `:5175`, trình duyệt dựng
sẵn. Tài khoản: tài khoản mẫu V24 (S), `letan` (TC-45, TC-05), một tài khoản bệnh nhân mới (TC-23). Đi các TC tầng M:
TC-01, 02, 05, 09, 11, 13, 15, 19, 21, 23, 25, 33, 36, 42, 45, 48, 52, 53, 56, 58, 60, 63, 66, 68, 72, 75, 78, 80, 81, 83,
94, 95. Ghi đạt/lỗi + ảnh (`scale: 0.5`) vào báo cáo. Phần không chạy được (vd. object MinIO thật cho TC-72) ghi rõ.

## 5. Rủi ro / điểm cần dev lưu ý (phát hiện khi viết kịch bản — chưa phải bug)

1. **Lịch mẫu BOOKED của V24 trở thành quá khứ** (TL item 5): sau vài ngày `myAppointments` trả chúng ở tab Sắp tới với
   ngày đã qua; `cancellable = false`. Chạy thật nên kiểm sớm sau khi migrate; không coi là lỗi.
2. **AC-15 "giờ trở lại trống"** dựa vào giả định mọi truy vấn slot loại CANCELLED (design 2.2.5) — TC-28 kiểm bằng HTTP
   thay vì tin giả định. `uq_appointment_doctor_slot` đã partial `WHERE status <> 'CANCELLED'` (V6), nên phần còn rủi
   ro là truy vấn grid slot / đếm ca ở service.
3. **AC-02 `from`**: design chỉ nhận `from` bắt đầu `/me/`; spec nói "quay lại đúng trang đã mở" — chỉ áp cho khu bệnh
   nhân là đủ với AC-02 (AC chỉ nói khu bệnh nhân). TC-02 kiểm cả query string.
4. **TC-44 (race)** dùng 2 thread + MockMvc trên DB thật; nếu chập chờn thì ghi `KNOWN_FLAKY.txt` mục [chập chờn] thay vì bỏ.

## 6. Tự chấm cổng kịch bản (qa-process.md, 5 mục)

| # | Mục | Kết quả | Bằng chứng |
|---|---|---|---|
| 1 | Mọi AC có đúng một dòng ánh xạ | ĐẠT | Bảng §2: 38 dòng AC-01…AC-38, không trùng, không thiếu (đếm theo spec §3) |
| 2 | AC có logic backend / race / migration / phân quyền → Integration/Unit | ĐẠT | Phân quyền AC-02/03/18/22/31/35 → I; hạn hủy AC-15/16 → U (biên phút) + I; race AC-20 → I (TC-44); migration AC-14/38 + V23 → I (TC-26, 84–86); tính `flag`/thay thế/DRAFT/sinh hiệu → U. Chỉ AC-01, AC-37 thuần Thủ công (thuần UI); AC-23 lọc client-side theo design D4 nên Thủ công + I cho dữ liệu đầu vào |
| 3 | AC Thủ công có steps + expected | ĐẠT | Mọi TC tầng M ở §1 có kịch bản (bước) + expected cụ thể (text hiển thị, route đích, kích thước) |
| 4 | Không còn AC mơ hồ | ĐẠT | Điểm hiểu ngầm đã có quyết định trong design/TL: mốc hạn hủy (GĐ-04), 404 thay 403 (design §4), "Dạng bào chế" = `drug.unit` (TL), 24 tháng (GĐ-13), `from` chỉ `/me/` (design §2.6). Ghi ở §5 để phiên task thấy |
| 5 | Endpoint mới có integration test gọi qua HTTP theo luồng thật | ĐẠT | Cả 6 endpoint qua `MockMvc` + JWT đăng nhập thật; lịch tạo bằng `POST /api/bookings` / API lễ tân trước khi list/hủy; bệnh án dùng dữ liệu V24 (chưa có API ký bệnh án) gọi không `@Transactional` để lộ lazy-load đơn thuốc → thuốc |

Kết luận tự chấm: đạt 5/5 — chờ phiên task duyệt (mô hình Phiên task: QA không tự duyệt, không đổi phase).
