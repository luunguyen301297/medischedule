# TEST PLAN (kịch bản — bước 1/2): Bệnh nhân tự đổi lịch hẹn (`patient-reschedule`, Flow C)

- **Trạng thái:** Kịch bản duyệt bởi phiên task (30/11/2026) — diff `main...feat/patient-reschedule` (d20384a + commit vá
  `RescheduleDialog`). Khi nhận "DUYỆT" kèm diff, QA đối chiếu test dev (TL Action Item 7): AC đã có test dev cùng hành vi thì bảng §2 trỏ sang test dev,
  test QA chỉ bổ sung nhánh thiếu và viết vào **cùng lớp test của dev**.
- **Nguồn:** BA spec `docs/tasks/patient-reschedule-ba-spec.md` (AC-01…AC-16, §4 hồi quy, GĐ-01…GĐ-09) · TL review
  `docs/reviews/design-review-patient-reschedule.md` (Action Item 1–7) · nền `docs/tests/patient-history-test-cases.md`.
- **Reviewer:** QA Engineer (session ph-qa)

## 0. Phạm vi & chiến lược

| Vùng | Lý do vào phạm vi |
|---|---|
| `POST /api/patient/appointments/{id}/reschedule` (`PatientAppointmentController`) → `AppointmentService.rescheduleByPatient` | Mới |
| `AppointmentService.place()` tách `assignSchedule(...)` (TL item 2) — dùng chung cho đặt mới của khách / bệnh nhân / lễ tân / yêu cầu bác sĩ | Đổi code dùng chung → hồi quy |
| Giới hạn lịch chờ theo ngày: query loại trừ chính lịch (`countPendingOnExcluding`) | Mới, cạnh `countPendingOn` (commit 39022be) |
| `MyAppointment` + `rescheduleCount`, `reschedulable`; `AppointmentRow` + `rescheduleCount` | Đổi DTO đọc |
| Web: `RescheduleDialog`, `AppointmentCard` (nút + dòng khóa), `BookingPage` (lễ tân "Đã đổi lịch N lần"), export `bookingApi` từ `@/features/landing` | UI → Thủ công + Chạy thật |
| Hồi quy spec §4 | Đặt mới 3 kênh, đặt hộ lễ tân, giới hạn 2 lịch/ngày, hủy bệnh nhân/lễ tân, `/admin/bookings`, hàng đợi |

Không đổi schema (`appointment.reschedule_count` CHECK 0..2 có sẵn ở V6) → không có migration để test.
Ngoài phạm vi: đổi người khám/triệu chứng, chọn giờ cụ thể, lễ tân đổi hộ, thông báo, mobile.

**Tầng test**

| Tầng | Dùng cho |
|---|---|
| Unit (Mockito, `Clock` cố định) | Thứ tự kiểm (TL item 3), hạn đổi biên phút, đếm lần đổi, so trùng lịch (TL item 4), chuyển có bác sĩ ↔ không bác sĩ, giới hạn theo ngày loại trừ chính lịch, `reschedulable` dùng cùng hàm deadline |
| Integration (`@SpringBootTest` + `MockMvc`, không `@Transactional`, DB `qa_patient_reschedule`) | Endpoint qua HTTP, phân quyền, phạm vi 404, rollback khi lỗi (count không tăng), giờ cũ trống lại, race giờ trống cuối, lễ tân thấy lịch mới, hàng đợi, hồi quy đặt/hủy |
| Thủ công (Chạy thật trên `:5175`) | Nút + dòng khóa trên thẻ, hộp thoại (tóm tắt, mặc định, 7 ngày, buổi mở), thông báo thành công/lỗi, "Đã đổi lịch N lần" ở `/admin/bookings`, mobile 360px |

**Luồng dữ liệu integration (cổng mục 5):** tài khoản `benhnhan` đăng nhập qua `/api/auth/login` → **đặt qua
`POST /api/bookings`** (cho người khác, SĐT test `09770009xx`; có/không chọn bác sĩ) → `GET /api/patient/appointments`
→ `POST …/reschedule`. Bác sĩ `bacsi` + phòng + `work_assignment` cho ngày mai/ngày kia dựng như
`WebBookingIntegrationTest#setUp`. Trạng thái không có API (CHECKED_IN tương lai, `reschedule_count = 2` sẵn) mới
chỉnh bằng SQL, ghi rõ trong test. Giờ trống lại kiểm bằng **lễ tân / khách đặt đúng bác sĩ đó qua HTTP** và nhận lại đúng
giờ cũ. Hạn giờ ở integration: chỉnh `system_setting booking.cancel_before_hours` (lớn để chặn), khôi phục ở `@AfterEach`.

## 1. Test cases

Ký hiệu: **U** Unit · **I** Integration (HTTP) · **M** Thủ công. **A** = `benhnhan`, **B** = tài khoản mẫu V24
(`benhnhan.mau@example.com`, tài khoản khác).

### 1.1 Điều kiện được đổi (AC-01 … AC-04)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-01 | U | `myAppointments` với lịch BOOKED còn hạn, count 0 / 1 / 2; lịch quá hạn; lịch CHECKED_IN | `reschedulable` = true / true / false; false; false. `rescheduleCount` trả đúng; `reschedulable` dùng cùng `cancelDeadline` với `cancellable` |
| TC-02 | I | A đặt hộ lịch ngày mai → `GET /api/patient/appointments` | Dòng có `rescheduleCount = 0`, `reschedulable = true` |
| TC-03 | M | Thẻ lịch Sắp tới đủ điều kiện | Nút "Đổi lịch" và "Hủy lịch" cùng một hàng, cả hai bấm được; dòng phụ "Tự đổi, hủy được đến HH:mm ngày dd/MM/yyyy"; không còn dòng "Còn N lần đổi lịch" (cập nhật UI 30/11) |
| TC-04 | U | `rescheduleByPatient` khi `rescheduleCount = 2` | 409 `RESCHEDULE_LIMIT`; không gọi `assignSchedule`, count không đổi |
| TC-05 | I | A đổi thành công 2 lần liên tiếp (qua HTTP) rồi đổi lần 3 | Lần 1, 2: 200, count 1 → 2; lần 3: 409 `RESCHEDULE_LIMIT`; danh sách: `reschedulable = false`, lịch giữ ngày/buổi lần 2 |
| TC-06 | M | Thẻ lịch đã đổi 2 lần (còn hạn) | "Đổi lịch" khóa, "Hủy lịch" vẫn bấm được; dòng phụ "Đã đổi lịch 2 lần, không đổi thêm được; muốn đổi vui lòng hủy và đặt lịch mới." |
| TC-07 | U | Hạn đổi (`Clock` cố định, `cancel_before_hours = 2`): (a) now = deadline đúng phút; (b) deadline + 1 phút; (c) lịch chưa xếp giờ → mốc đầu buổi của lịch HIỆN TẠI; (d) lịch cũ thiếu cả `start_at` và `work_shift_id` | (a) cho đổi; (b) 409 `RESCHEDULE_TOO_LATE` message "Chỉ đổi được trước giờ hẹn 2 giờ. Vui lòng gọi phòng khám."; (c) đúng theo đầu buổi cũ (không theo ngày mới); (d) 409 `RESCHEDULE_TOO_LATE`, không 500 |
| TC-08 | I | Đặt `booking.cancel_before_hours = 500` → A đổi lịch ngày mai | 409 `RESCHEDULE_TOO_LATE` "…500 giờ…"; danh sách `reschedulable = false`; lịch không đổi |
| TC-09 | M | Lịch quá hạn (setting lớn trên DB dev, hoặc lịch hôm nay đã qua mốc giờ hẹn − N) | Cả "Đổi lịch" và "Hủy lịch" khóa; dòng phụ "Chỉ đổi, hủy được trước giờ hẹn N giờ. Vui lòng gọi phòng khám." |
| TC-10 | U | Trạng thái CHECKED_IN / IN_PROGRESS / DONE / NO_SHOW / CANCELLED (thuộc tài khoản) | 409 `NOT_RESCHEDULABLE` "Lịch đã thay đổi trạng thái, vui lòng tải lại" |
| TC-11 | U | Thứ tự kiểm (TL item 3): lịch tài khoản khác ở CHECKED_IN + count 2 + quá hạn; id không tồn tại; lịch của mình CHECKED_IN + count 2 | Hai ca đầu: 404 `APPOINTMENT_NOT_FOUND` (phạm vi trước mọi kiểm khác); ca 3: 409 `NOT_RESCHEDULABLE` (trạng thái trước số lần); `lockById` gọi đầu tiên |
| TC-12 | I | B đổi lịch BOOKED của A; B đổi id không tồn tại; A đổi lịch NO_SHOW `MAU24AAE` của B | Cả 3: 404 cùng body; lịch không đổi |
| TC-13 | I | A đổi: lịch đã hủy; lịch CHECKED_IN (SQL); lịch BOOKED_FOR do A đặt hộ; lịch do lễ tân đặt cho hồ sơ SELF của A (GĐ-08) | 409 `NOT_RESCHEDULABLE`; 409; 200; 200 |
| TC-14 | I | Không token; token `admin`/`bacsi`/`letan`/`duocsi` gọi `POST …/reschedule` | 401; 403 ×4; lịch không đổi |

### 1.2 Chọn lịch mới (AC-05 … AC-14)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-15 | M | Bấm "Đổi lịch" trên thẻ có bác sĩ và thẻ chưa xếp bác sĩ (UI lần 2, 30/11) | Hộp căn giữa màn hình, thân hộp tự cuộn, tiêu đề + nút luôn hiện; tóm tắt lịch hiện tại (mã, người khám, ngày, buổi, giờ, bác sĩ/chuyên khoa); chuyên khoa + bác sĩ (không bắt buộc) mặc định theo lịch hiện tại; **ngày** = dải 7 ô (hôm nay → +6), ô ngày lịch hiện tại viền đứt và vẫn chọn được; **buổi** = 3 ô như form trang chủ, không chọn sẵn; buổi hôm nay đã kết thúc bị khóa; ở ngày lịch hiện tại, ô buổi của lịch hiện tại khóa + ghi "Lịch hiện tại"; bấm xác nhận khi chưa chọn buổi → "Chọn buổi khám" |
| TC-16 | I | A đặt chưa xếp bác sĩ ngày mai → đổi sang `bacsi` ngày kia, buổi X | 200: `doctorName` = bác sĩ, `designated = true`, `startAt` = giờ trống sớm nhất của bác sĩ trong buổi X (so với `GET /api/reception/slots`), `visitDate` mới; `designationFee` theo quy tắc đặt mới (0) |
| TC-17 | U | Đổi có chọn bác sĩ / không chọn bác sĩ | Có: gọi `assignSchedule` với doctor, `designated = true`; không: `shiftId`, `doctorId`, `startAt` = null, `designated = false`, `specialtyId` theo lựa chọn |
| TC-18 | I | A đặt có bác sĩ (giờ G) → đổi sang ngày kia không chọn bác sĩ, chọn chuyên khoa | 200: `doctorName = null`, `startAt = null`, `designated = false`, `specialtyName` mới; DB `shift_id`, `doctor_id` NULL |
| TC-19 | M | Thành công | `message.success` nêu ngày, buổi, giờ (nếu có), bác sĩ mới; thẻ cập nhật không F5; dòng phụ "Tự đổi, hủy được đến …" theo mốc giờ mới |
| TC-20 | I | Sau TC-16/TC-18: đọc lại danh sách + DB | `bookingCode`, `patientId`, `symptoms`, `channel` giữ nguyên; `rescheduleCount` +1; **giờ G cũ của `bacsi` trống lại**: lễ tân đặt `bacsi` đúng giờ G ngày cũ qua `POST /api/reception/appointments` → 201 (trước khi đổi → 409 `SLOT_TAKEN`) |
| TC-21 | U | So trùng (TL item 4): cùng ngày+buổi+bác sĩ; cùng ngày+buổi, không bác sĩ, cùng chuyên khoa; lịch có bác sĩ → đổi không chọn bác sĩ cùng ngày+buổi; khác chuyên khoa | 400 `SAME_SCHEDULE` "Lịch mới trùng lịch hiện tại"; 400; **không** chặn (chuyển sang chưa xếp); không chặn |
| TC-22 | I | A gửi đổi trùng lịch hiện tại (qua API — trên UI lần 2 không chọn được vì ô buổi của lịch hiện tại bị khóa) | 400 `SAME_SCHEDULE`; `reschedule_count` không tăng |
| TC-22b | M | UI lần 2: chọn ngày của lịch hiện tại | Ô buổi của lịch hiện tại khóa + "Lịch hiện tại" → không tạo được yêu cầu trùng từ UI; đổi sang buổi khác cùng ngày được. Hệ quả cố ý: không đổi riêng bác sĩ mà giữ nguyên ngày + buổi |
| TC-23 | I | Đổi sang: ngày hôm qua; ngày +7; buổi `active = false`; buổi hôm nay đã kết thúc (chọn buổi có `end_time` < giờ hiện tại nếu có, không thì Unit); chuyên khoa ngừng hoạt động; bác sĩ không có `work_assignment` buổi đó; thiếu `date`/`workShiftId` | Lỗi như đặt mới (`SLOT_INVALID`/`SHIFT_ENDED`/`SPECIALTY_INVALID`/mã "bác sĩ không làm buổi"/400 validation); lịch giữ nguyên (ngày, bác sĩ, giờ), count không tăng |
| TC-24 | I | `bacsi` kín lịch buổi mới (đặt kín các slot qua lễ tân hoặc `max_patients` nhỏ) → A đổi sang bác sĩ đó | 409 `DOCTOR_FULL` "Bác sĩ đã kín lịch buổi này…"; lịch giữ nguyên, **count không tăng** (rollback, GĐ-06); ca khám mới không bị tạo dư slot |
| TC-25 | U | Giới hạn theo ngày: SĐT có 2 BOOKED khác ở ngày mới → chặn; SĐT có 2 BOOKED ở ngày cũ gồm chính lịch đang đổi, đổi sang cùng ngày (buổi khác) → không chặn | `TOO_MANY_PENDING`; cho đổi (query loại trừ id) |
| TC-26 | I | SĐT người khám có 2 lịch ngày kia + lịch L ngày mai → đổi L sang ngày kia | 409 `TOO_MANY_PENDING` (thông báo giới hạn theo ngày hiện có); L giữ nguyên, count không tăng |
| TC-27 | I | SĐT có 2 lịch ngày mai (L1 buổi Sáng, L2) → đổi L1 sang buổi Tối cùng ngày | 200 (không bị chặn bởi chính L1); vẫn 2 lịch chờ trong ngày |
| TC-28 | I | Race (AC-13): `bacsi` còn đúng 1 giờ trống trong buổi; luồng 1 A đổi lịch sang bác sĩ đó, luồng 2 khách đặt cùng bác sĩ (`CountDownLatch`, lặp 3 vòng) | Không có 2 lịch cùng `(doctor_id, start_at)` khác CANCELLED; một bên được giờ đó, bên kia được giờ kế tiếp hoặc 409 `DOCTOR_FULL`/`SLOT_TAKEN`; nếu A thua thì lịch A giữ nguyên + count không tăng |
| TC-29 | I | A lấy danh sách (`reschedulable = true`) → `letan` hủy lịch đó → A đổi; tương tự với check-in (SQL, vì check-in chỉ làm hôm nay) | 409 `NOT_RESCHEDULABLE`; lịch giữ trạng thái/lý do của lễ tân |
| TC-30 | M | Mở hộp đổi lịch, lễ tân hủy lịch đó, bấm xác nhận | Báo "Lịch đã thay đổi trạng thái, vui lòng tải lại", danh sách tải lại |
| TC-31 | M | Hộp thoại: lỗi kín lịch / trùng lịch / quá giới hạn ngày | Thông báo tiếng Việt từ server, hộp thoại không đóng mất lựa chọn (hoặc đóng và thẻ giữ nguyên), số lần đổi không tăng |

### 1.3 Phía phòng khám (AC-15)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-32 | I | Sau khi A đổi lịch từ ngày mai/`bacsi` sang ngày kia: `GET /api/reception/appointments?from=<ngày cũ>&to=<ngày cũ>` và `?from=<ngày mới>…` | Không còn ở ngày cũ; có ở ngày mới với bác sĩ/buổi mới, `rescheduleCount = 1` |
| TC-33 | I | Lịch đổi sang hôm nay (buổi còn mở) → `letan` check-in → `GET /api/reception/queue` | Lịch vào hàng đợi đúng bác sĩ/phòng mới, STT cấp theo ca mới; ca cũ không còn |
| TC-34 | M | `/admin/bookings` ngày mới | Dòng lịch ghi "Đã đổi lịch 1 lần"; lịch chưa đổi không ghi |

### 1.4 Chung (AC-16)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-35 | M | 360×800, mở hộp đổi lịch | Các lựa chọn một cột, nút cao ≥ 44px (`getBoundingClientRect`), `scrollWidth` = 360 |

### 1.5 Hồi quy (spec §4, TL item 2/7)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-36 | I | Chạy lại nguyên `WebBookingIntegrationTest` (khách, bản thân, người khác, chọn bác sĩ giờ sớm nhất, kín bác sĩ, rate limit, đồng thời), **không sửa assertion** | Xanh |
| TC-37 | U+I | `AppointmentServiceTest` (đặt hộ lễ tân, khung 7 ngày, kín/chưa xếp, giới hạn) + `AppointmentIntegrationTest` (đặt hộ, slot bị khóa, `/admin/bookings`), không sửa assertion | Xanh |
| TC-38 | U+I | Giới hạn 2 lịch/ngày khi đặt mới (`countPendingOn` vẫn dùng cho đặt mới): `AppointmentIntegrationTest#thirdPendingForPhoneIsRejected`, test giới hạn theo ngày của commit 39022be | Xanh; đặt mới không bị ảnh hưởng bởi query loại trừ |
| TC-39 | U+I | Hủy bệnh nhân/lễ tân: `PatientAppointmentServiceTest` (cancel*), `ReceptionDeskServiceTest#cancelAllowsCheckedIn…`, `PatientAreaIntegrationTest` (cancel*) | Xanh; lịch đã đổi vẫn hủy được và `cancellable` dùng mốc giờ mới |
| TC-40 | I | Hàng đợi + yêu cầu đặt bác sĩ (dùng `place()`): `ReceptionDeskIntegrationTest`, `DoctorRequestIntegrationTest`, `DoctorRequestServiceTest` | Xanh |
| TC-41 | — | `npm run typecheck` trong `web/` | exit 0 |

## 2. Bảng ánh xạ AC → tầng test (16/16 AC)

Lớp dự kiến (đổi theo lớp test của dev khi có diff): **PAST** = `booking/service/PatientAppointmentServiceTest`,
**AST** = `booking/service/AppointmentServiceTest`, **PAI** = `patient/PatientAreaIntegrationTest`.

| AC | Tầng test | File spec (dự kiến) | TC |
|---|---|---|---|
| AC-01 | Unit + Integration + Thủ công | PAST `myAppointmentsMapsReschedulable`; PAI `listShowsRescheduleCountAndReschedulable` | TC-01, TC-02, TC-03 |
| AC-02 | Unit + Integration + Thủ công | PAST `rescheduleLimitAfterTwo`; PAI `thirdRescheduleIsBlocked` | TC-04, TC-05, TC-06 |
| AC-03 | Unit + Integration + Thủ công | PAST `rescheduleDeadlineBoundaries`; PAI `rescheduleTooLateUsesSetting` | TC-07, TC-08, TC-09 |
| AC-04 | Unit + Integration | PAST `rescheduleStatusAndScopeOrder`; PAI `rescheduleOutOfScopeIs404`, `rescheduleWrongStatusIs409`, `staffAndAnonymousCannotReschedule` | TC-10, TC-11, TC-12, TC-13, TC-14 |
| AC-05 | Thủ công | Chạy thật — steps TC-15 (UI lần 2) | TC-15 |
| AC-06 | Unit + Integration + Thủ công | PAST `rescheduleWithDoctorAssignsEarliestSlot`; PAI `rescheduleToDoctorGetsEarliestFreeSlot` | TC-16, TC-17, TC-19 |
| AC-07 | Unit + Integration | PAST `rescheduleWithoutDoctorClearsDoctorAndTime`; PAI `rescheduleToUnassignedClearsDoctor` | TC-17, TC-18 |
| AC-08 | Integration | PAI `rescheduleKeepsCodeAndFreesOldSlot` | TC-20 |
| AC-09 | Unit + Integration + Thủ công | PAST `sameScheduleRules`; PAI `sameScheduleIsRejectedAndNotCounted`; UI chặn từ đầu (TC-22b) | TC-21, TC-22, TC-22b |
| AC-10 | Integration + Thủ công | PAI `invalidNewScheduleKeepsAppointment` | TC-23, TC-31 |
| AC-11 | Integration + Thủ công | PAI `doctorFullRollsBackAndNotCounted` | TC-24, TC-31 |
| AC-12 | Unit + Integration | PAST `perDayLimitExcludesItself`; PAI `perDayLimitOnNewDate`, `sameDayRescheduleNotBlockedByItself` | TC-25, TC-26, TC-27 |
| AC-13 | Integration | PAI `concurrentRescheduleAndBookingNeverDoubleBookSlot` | TC-28 |
| AC-14 | Integration + Thủ công | PAI `receptionChangedStatusGives409OnReschedule` | TC-29, TC-30 |
| AC-15 | Integration + Thủ công | PAI `receptionListAndQueueShowNewSchedule` | TC-32, TC-33, TC-34 |
| AC-16 | Thủ công | Chạy thật 360px — steps TC-35 | TC-35 |

Hồi quy: TC-36…TC-41 (lớp có sẵn, không sửa assertion — TL item 2).

## 3. Lựa chọn test để chạy (bước 2)

Một lệnh, DB `qa_patient_reschedule`:

- **Unit:** `PatientAppointmentServiceTest, AppointmentServiceTest, ReceptionDeskServiceTest, DoctorRequestServiceTest` (+ lớp unit mới của dev).
- **Integration:** `PatientAreaIntegrationTest, WebBookingIntegrationTest, AppointmentIntegrationTest, ReceptionDeskIntegrationTest, DoctorRequestIntegrationTest` (5 lớp < 8 → một process).
- Bỏ: `emr`, `pharmacy`, `clinic`, `schedule`, `auth` (không bị chạm — xác nhận lại theo diff). Web: `npm run typecheck`.

## 4. Chạy thật (bắt buộc — đổi FE + endpoint)

Backend dev (`localhost:5435/medischedule`, kiểm `DB_URL` trong `.env`) + web `:5175`. Tài khoản `benhnhan` (đặt hộ lịch
test SĐT `0977000899` qua UI/API) và `letan`. Đi TC tầng M: TC-03, 06, 09, 15, 19, 30, 31, 34, 35. TC-06/TC-09 cần lịch đã
đổi 2 lần / setting lớn: tạo bằng chính luồng đổi 2 lần; TC-09 chỉ làm nếu được phép đổi setting trên DB dev, không thì
ghi "chưa kiểm" (đã có TC-08 tự động).

## 5. Rủi ro / điểm cần dev lưu ý (chưa phải bug)

1. **Rollback khi lỗi sau `assignSchedule`:** `assignSchedule` có thể tạo ca khám (`shift`) lười; nếu sau đó chặn
   `TOO_MANY_PENDING`/`SLOT_TAKEN` thì cả transaction phải rollback — TC-24/TC-26 kiểm `reschedule_count` và lịch giữ
   nguyên qua HTTP (không `@Transactional` ở test).
2. **Hạn đổi theo lịch HIỆN TẠI** (GĐ-03): đổi từ lịch xa sang lịch hôm nay sát giờ vẫn hợp lệ nếu lịch hiện tại còn hạn;
   ngày mới chỉ bị chặn bởi quy tắc đặt lịch (buổi đã kết thúc). TC-07(c) kiểm mốc dùng lịch cũ.
3. **Khóa:** thứ tự dòng lịch → ca khám → SĐT (TL item 3). TC-28 kiểm không trùng slot; nếu chập chờn → ghi
   `KNOWN_FLAKY.txt` [chập chờn], không bỏ.
4. **`SAME_SCHEDULE` khi lịch hiện tại có bác sĩ và lần đổi chỉ chọn chuyên khoa:** theo TL item 4 là "khác" (chuyển sang
   chưa xếp) — TC-21 kiểm đúng hướng này.

## 6. Tự chấm cổng kịch bản (qa-process.md, 5 mục)

| # | Mục | Kết quả | Bằng chứng |
|---|---|---|---|
| 1 | Mọi AC có đúng một dòng ánh xạ | ĐẠT | §2: 16 dòng AC-01…AC-16, không trùng, không thiếu (đếm theo spec §3) |
| 2 | AC logic backend / race / phân quyền → Integration/Unit | ĐẠT | Phân quyền + phạm vi AC-04 → U + I (401/403/404); race AC-13 → I (TC-28); hạn giờ AC-03 → U biên phút + I; rollback/đếm lần AC-02/09/11/12 → I; xếp giờ AC-06/07 → U + I. Chỉ AC-05, AC-16 thuần Thủ công (UI) |
| 3 | AC Thủ công có steps + expected | ĐẠT | TC-03/06/09/15/19/30/31/34/35 có bước + text/kích thước mong đợi |
| 4 | Không còn AC mơ hồ | ĐẠT | Điểm hiểu ngầm đã có quyết định ở TL: mã lỗi (item 1), thứ tự kiểm (item 3), quy tắc trùng (item 4), mốc hạn = lịch hiện tại (GĐ-03); ghi ở §5 |
| 5 | Endpoint mới có integration test qua HTTP theo luồng thật | ĐẠT | `POST …/reschedule` gọi qua MockMvc + JWT thật, lịch tạo bằng `POST /api/bookings` / API lễ tân trước đó; giờ cũ trống lại kiểm bằng đặt lại qua HTTP; không `@Transactional` để lộ lỗi rollback/lazy-load |

Kết luận tự chấm: đạt 5/5 — chờ phiên task duyệt.
