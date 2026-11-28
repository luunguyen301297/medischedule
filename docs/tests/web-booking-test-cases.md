# Test cases: Đặt lịch khám từ trang chủ (web-booking)

Spec: `docs/tasks/web-booking-ba-spec.md` (AC-01…AC-20, GĐ-01…08). Design: `docs/design/web-booking-tech-design.md`.
Review: `docs/reviews/design-review-web-booking.md`.

## 2b. Ánh xạ AC → tầng test → file

IT = `backend/src/test/java/vn/medischedule/booking/WebBookingIntegrationTest.java` (QA, mới: dev chưa có IT cho hai
endpoint web);
UT-A = `.../booking/service/AppointmentServiceTest.java`, UT-R = `.../booking/service/BookingRateLimiterTest.java`,
UT-P = `.../patient/service/PatientServiceTest.java` (test của dev, không viết lại);
IT-S = `AppointmentIntegrationTest` (dev, đặt hộ).

| AC | Tầng | Test |
|---|---|---|
| AC-01 khách đặt không chỉ định → BOOKED, chưa xếp bác sĩ/giờ, kênh GUEST, chuyên khoa, mã lịch + tóm tắt trong response | Integration | IT `guestBooksWithoutDoctorThenReceptionSeesChannelAndSymptoms` (201, DB: channel GUEST, status BOOKED, doctor null, designated false, specialty; response chỉ 10 field gọn); UT-A `guestUnassignedStoresNoSymptomsWhenBlank`. Hiển thị mã lịch ở màn thành công: xem AC-19 |
| AC-02 SĐT + tên trùng (không phân biệt hoa/thường, khoảng trắng) dùng lại hồ sơ; khác thì tạo mới nguồn GUEST, chưa gắn tài khoản | Integration + Unit | IT cùng test trên (tên "  KHÁCH   qa " → vẫn 1 hồ sơ; tên khác → 2 hồ sơ; source GUEST, owner null); UT-P `guestBookingReusesSameNameOrCreatesGuestSourceProfile`, `sameNameIgnoringCaseAndSpacesReusesProfile` |
| AC-03 đủ N lịch chờ theo SĐT → 409 TOO_MANY_PENDING, không lưu | Integration + Unit | IT `guestBooksWithoutDoctor…` (lịch thứ 3 → 409, đếm DB vẫn 2; hủy bởi lễ tân thì đặt lại được), `patientBooksForSelfUsingAccountDataNotBrowserData`; UT-A `guestTooManyPendingCreatesNoProfile` |
| AC-04 quá 10 lần / 10 phút → 429 RATE_LIMITED | Integration + Unit | IT `guestIsRateLimitedPerIpAfterTenSubmissions` (10 lần bị 400 vẫn tính, lần 11 → 429 + thông báo, IP khác không bị), `patientIsRateLimitedPerAccountAfterTenSubmissions` (khóa theo tài khoản, khách không bị tính chung); UT-R `eleventhRequestInWindowIsRejectedAndOtherKeysAreIndependent`, `oldRequestsLeaveTheWindow` |
| AC-05 họ tên trống / SĐT sai / triệu chứng > 500 → 400 báo đúng ô | Integration | IT `guestInvalidInputIsFieldErrorAndNothingSaved` (fullName, phone, symptoms; SĐT không bắt đầu 0, 11 số, 9 số; thiếu date / workShiftId), `patientEndpointRejectsStaffAndAnonymousAndBadInput` (other.phone, other.fullName, symptoms); biên 500 ký tự được nhận: IT `guestSymptomsBoundaryAndBlankStoredAsNull`. Chặn trước ở form: Thủ công T1 |
| AC-06 bệnh nhân đặt cho mình: hồ sơ SELF của tài khoản, kênh WEB, SĐT/họ tên từ tài khoản, bỏ qua dữ liệu trình duyệt | Integration + Unit | IT `patientBooksForSelfUsingAccountDataNotBrowserData` (body gửi kèm fullName/phone giả → bị bỏ qua); UT-A `patientForSelfUsesAccountNameAndPhone` |
| AC-07 chưa có hồ sơ SELF → tạo từ tài khoản (nguồn APP); có rồi → dùng lại | Integration + Unit | IT `patientBooksForSelfUsingAccountDataNotBrowserData` (trước: 0 hồ sơ; sau lần 1: 1 SELF/APP; lần 2 vẫn 1); UT-P `selfProfileIsReusedOrCreatedForAccount` |
| AC-08 tài khoản chưa có SĐT → 400 PHONE_REQUIRED | Integration + Unit | IT `patientWithoutPhoneIsRejected`; UT-A `patientWithoutPhoneIsRejected` |
| AC-09 đặt cho người khác: hồ sơ theo họ tên + SĐT người khám, không gắn tài khoản, kênh WEB, giới hạn theo SĐT người khám | Integration + Unit | IT `patientBooksForSomeoneElseUsesTheirPhoneForLimitAndProfile` (owner null, booker_phone = SĐT người khám, lần 3 → 409, đặt cho mình vẫn được); UT-A `patientForOtherUsesOtherPhoneForLimitAndProfile` |
| AC-10 nhân viên / chưa đăng nhập không đặt được kênh WEB | Integration + Thủ công | IT `patientEndpointRejectsStaffAndAnonymousAndBadInput` (letan, bacsi → 403; không token → 401; không tạo lịch); lời hướng dẫn "Đặt lịch hộ" trên UI: Thủ công T4 |
| AC-11 ngày ngoài [hôm nay, +6], buổi đã đóng, buổi hôm nay đã qua → từ chối đúng thông báo | Integration + Unit | IT `guestDateShiftDoctorAndSpecialtyRulesAreRejected` (hôm qua, +7 → DATE_OUT_OF_RANGE, +6 vẫn 201, buổi không tồn tại → "Buổi khám không còn mở"); "buổi hôm nay đã kết thúc" phụ thuộc giờ thật nên ở UT-A `unassignedBookingChecksShiftEndAndSpecialty`, `dateOutsideSevenDaysIsRejected` |
| AC-12 chọn bác sĩ → xếp giờ trống sớm nhất (hôm nay bỏ giờ đã qua), lưu bác sĩ + giờ + chuyên khoa, đánh dấu chỉ định | Integration + Unit | IT `guestPicksDoctorGetsEarliestFreeSlotsAndThenDoctorIsFull` (lịch 1 = đầu ca, lịch 2 = +15 phút, designated, doctor_id, specialty, lưới lễ tân khóa 2 giờ đầu), `patientPicksDoctorGetsEarliestSlot`; UT-A `guestWithDoctorGetsEarliestFreeSlotSkippingTakenAndPast` (bỏ giờ đã qua / đã đặt) |
| AC-13 bác sĩ hết giờ / ca đủ người → 409 DOCTOR_FULL, không lưu | Integration + Unit | IT `guestPicksDoctorGetsEarliestFreeSlotsAndThenDoctorIsFull` (ca max 2, đủ 2 → DOCTOR_FULL + đúng thông báo, 0 lịch lưu); UT-A `guestWithDoctorFullIsRejected` |
| AC-14 bác sĩ không trực buổi → "Bác sĩ không trực buổi này" | Integration + Unit | IT `guestDateShiftDoctorAndSpecialtyRulesAreRejected` (ngày không có phân ca → NOT_ON_SHIFT); UT-A `doctorNotOnShiftIsRejected` |
| AC-15 hai người cùng đặt một bác sĩ: không bao giờ trùng giờ | Integration | IT `concurrentGuestsForSameDoctorGetDistinctSlots` (4 request song song, ca khám chưa sinh: 4 × 201, 4 `start_at` khác nhau trong DB) |
| AC-16 chuyên khoa không hoạt động → SPECIALTY_INVALID | Integration + Unit | IT `guestDateShiftDoctorAndSpecialtyRulesAreRejected` (specialtyId không tồn tại); UT-A `unassignedBookingChecksShiftEndAndSpecialty` |
| AC-17 triệu chứng lưu đã cắt khoảng trắng, trống = không có, có trong dữ liệu danh sách | Integration + Unit | IT `guestBooksWithoutDoctor…` ("  Đau đầu  " → "Đau đầu", list có `symptoms`), `patientBooksForSelfUsing…`, `guestSymptomsBoundaryAndBlankStoredAsNull` ("   " → NULL, 500 ký tự lưu đủ); UT-A `guestUnassignedStoresNoSymptomsWhenBlank` |
| AC-18 lễ tân/quản trị thấy lịch ở `/admin/bookings` với kênh GUEST/WEB, không có người đặt hộ, hủy được | Integration + Thủ công | IT `guestBooksWithoutDoctor…` (GET /api/reception/appointments: channel GUEST, createdByName null, hủy 200), `patientBooksForSelfUsing…` (channel WEB); nhãn "Web – khách" / "Web – tài khoản" trong cột Kênh đặt: Thủ công T3 |
| AC-19 màn thành công: mã lịch, tóm tắt, lời nhắn gọi xác nhận; lỗi giữ nguyên form + thông báo tiếng Việt | Thủ công (phần dữ liệu: Integration) | Dữ liệu response đủ cho tóm tắt: IT `guestBooksWithoutDoctor…` (bookingCode, visitDate, workShift*, specialtyName, patientName, phone), `guestPicksDoctor…` (doctorName, startAt). Hiển thị + giữ form: Thủ công T2, T5 |
| AC-20 bấm nhiều lần chỉ gửi một request | Thủ công | T6 (chỉ quan sát được qua UI; phía server đã có AC-03/AC-04 chặn lặp) |
| Migration V21: kênh WEB + cột `symptoms` VARCHAR(500) nullable | Integration | IT `migrationV21AddsWebChannelAndSymptomsColumn` (flyway version 21 success, độ dài 500, nullable, CHECK có WEB); các IT ghi kênh WEB ở trên chứng minh CHECK nhận giá trị mới |
| Hồi quy đặt hộ (spec §4): kênh STAFF, symptoms null, giới hạn SĐT, chống trùng giờ | Integration | IT `staffBookingStillUsesStaffChannelWithoutSymptoms`; IT-S `receptionistBooksNewPatientThenSlotIsTakenAndListed`, `unassignedBookingIsListedByShiftWithoutDoctor`, `thirdPendingForPhoneIsRejected`, `invalidInputIsRejected`; UT-A các test đặt hộ có sẵn |
| Phân quyền endpoint: public mở cho khách; /api/bookings chỉ PATIENT | Integration | IT `guest…` (không token vẫn 201), `patientEndpointRejectsStaffAndAnonymousAndBadInput` |

Tổng: 20 AC (+ migration, hồi quy, phân quyền) → Integration 18 (AC-01…AC-18, nhiều AC có thêm UT của dev) / Unit mới 0
(dev đã có UT-A, UT-R, UT-P) / Thủ công 2 (AC-19 phần hiển thị, AC-20). AC-05, AC-10, AC-18 còn phần UI nằm trong bước
thủ công; phần backend của chúng đã có Integration.

## Kiểm thủ công (UI) — dành cho bước "Chạy thật" của phiên giao việc

Chuẩn bị: backend + web chạy (DB dev hoặc `qa_web_booking`), tài khoản `benhnhan` / `letan` (mật khẩu `demo@123`),
bác sĩ `bacsi` có phân ca trong 7 ngày tới.

| # | AC | Steps | Expected |
|---|---|---|---|
| T1 | AC-05 | Chưa đăng nhập, mở trang chủ, form "Đặt lịch khám". Bỏ trống họ tên; nhập SĐT `12345`; nhập triệu chứng > 500 ký tự; bấm Đặt lịch | Form chặn trước, báo lỗi đúng từng ô (họ tên, SĐT, triệu chứng), không gửi request |
| T2 | AC-01, AC-19 | Khách: chọn ngày mai, một buổi, chuyên khoa, không chọn bác sĩ, nhập họ tên + SĐT hợp lệ + triệu chứng, bấm Đặt lịch | Màn thành công: mã lịch 8 ký tự, tóm tắt (chuyên khoa, buổi, ngày; không có giờ/bác sĩ), lời nhắn phòng khám sẽ gọi SĐT xác nhận. Lặp với bác sĩ đang trực: hiện thêm tên bác sĩ + giờ đã xếp |
| T3 | AC-18 | Đăng nhập `letan`, `/admin/bookings`, khoảng ngày chứa ngày khám | Thấy lịch vừa đặt; cột Kênh đặt "Web – khách" (lịch khách), "Web – tài khoản" (lịch bệnh nhân đăng nhập); không có tên nhân viên đặt hộ; hủy được |
| T4 | AC-06, AC-09, AC-10 | Đăng nhập `benhnhan`: bấm "Đặt lịch khám cho bạn" rồi xác nhận; sau đó chọn "Đặt lịch cho người khác" nhập tên + SĐT. Rồi đăng nhập `letan`, vào trang chủ và thử đặt (nếu form hiện) | Bệnh nhân đặt được cả hai cách, không phải nhập lại họ tên/SĐT khi đặt cho mình. Nhân viên (nếu gửi được) nhận thông báo hướng dẫn dùng "Đặt lịch hộ", không tạo lịch |
| T5 | AC-19 | Gây lỗi từ máy chủ (đặt lịch thứ 3 cùng SĐT, hoặc bác sĩ kín lịch) | Hiện thông báo lỗi tiếng Việt; dữ liệu đã nhập vẫn còn nguyên; ô lỗi nào thì gắn đúng ô đó |
| T6 | AC-20 | Bấm "Đặt lịch khám" liên tục nhiều lần khi đang gửi (mở DevTools Network, throttle Slow 3G) | Nút khóa (loading) trong lúc chờ, chỉ 1 request POST được gửi, chỉ 1 lịch được tạo |

## Cổng kịch bản (tự chấm, 2026-11-28)

1. Mỗi AC có đúng một dòng ánh xạ: đạt, AC-01…AC-20 ở bảng 2b (đủ 20 dòng, thêm 4 dòng migration/hồi quy/phân quyền).
2. AC có logic backend / race / migration / phân quyền ánh xạ Integration hoặc Unit: đạt. Race AC-15 → IT
   `concurrentGuestsForSameDoctorGetDistinctSlots`; migration → `migrationV21…`; phân quyền AC-10 → IT 403/401.
   Chỉ AC-19 (hiển thị) và AC-20 nằm ở Thủ công, không có logic backend.
3. AC Thủ công có steps + expected: đạt, T1…T6 ở trên.
4. Không còn AC mơ hồ: đạt. Điểm cần xác nhận không chặn: `WebBookingResponse` không trả mã hồ sơ (đúng thiết kế); giờ
   AC-11 "buổi hôm nay đã kết thúc" chỉ kiểm bằng unit (phụ thuộc đồng hồ thật).
5. Endpoint mới/đổi có integration qua HTTP: đạt. `POST /api/public/bookings`, `POST /api/bookings` đều qua MockMvc
   (JWT thật từ `/api/auth/login`), dữ liệu đi theo luồng thật (đặt → GET /api/reception/appointments → hủy), không seed
   lịch/hồ sơ trực tiếp bằng SQL trước lệnh gọi (chỉ phân ca và cấu hình bác sĩ như test đặt hộ của dev).

Kịch bản tự duyệt theo checklist §3.4 (2026-11-28).

## Kết quả chạy

Lệnh (DB `qa_web_booking`; `.env` nạp từ `D:/medischedule/.env` vì worktree không có `.env`):

```
(set -a; . /d/medischedule/.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url web-booking)"; cd backend && ./mvnw -q test -Dtest='WebBookingIntegrationTest,AppointmentServiceTest,BookingRateLimiterTest,PatientServiceTest,AppointmentIntegrationTest,DoctorRequestIntegrationTest')
```

Exit 0. Số test theo báo cáo surefire (`backend/target/surefire-reports`):

```
WebBookingIntegrationTest:        Tests run: 15, Failures: 0, Errors: 0, Skipped: 0   (mới, QA)
AppointmentIntegrationTest:       Tests run: 5,  Failures: 0, Errors: 0, Skipped: 0
DoctorRequestIntegrationTest:     Tests run: 5,  Failures: 0, Errors: 0, Skipped: 0
AppointmentServiceTest:           Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
BookingRateLimiterTest:           Tests run: 2,  Failures: 0, Errors: 0, Skipped: 0
PatientServiceTest:               Tests run: 4,  Failures: 0, Errors: 0, Skipped: 0
```

Chạy lại riêng `WebBookingIntegrationTest` lần hai: 15/15 xanh (kiểm tính ổn định của ca song song AC-15).

Test mới (15, `WebBookingIntegrationTest`): `migrationV21AddsWebChannelAndSymptomsColumn`,
`guestBooksWithoutDoctorThenReceptionSeesChannelAndSymptoms`, `guestSymptomsBoundaryAndBlankStoredAsNull`,
`guestPicksDoctorGetsEarliestFreeSlotsAndThenDoctorIsFull`, `concurrentGuestsForSameDoctorGetDistinctSlots`,
`guestDateShiftDoctorAndSpecialtyRulesAreRejected`, `guestInvalidInputIsFieldErrorAndNothingSaved`,
`guestIsRateLimitedPerIpAfterTenSubmissions`, `patientBooksForSelfUsingAccountDataNotBrowserData`,
`patientWithoutPhoneIsRejected`, `patientBooksForSomeoneElseUsesTheirPhoneForLimitAndProfile`,
`patientEndpointRejectsStaffAndAnonymousAndBadInput`, `patientPicksDoctorGetsEarliestSlot`,
`patientIsRateLimitedPerAccountAfterTenSubmissions`, `staffBookingStillUsesStaffChannelWithoutSymptoms`.

Cách cô lập: mỗi test dùng IP riêng (`setRemoteAddr`) và xóa bộ đếm `BookingRateLimiter` (bean singleton) trong
`@BeforeEach` bằng `ReflectionTestUtils`; SĐT test dạng `09770007xx`, dọn trong `@AfterEach`; SĐT tài khoản `benhnhan`
được đặt tạm rồi trả về giá trị cũ.

Chạy thật (phiên giao việc làm, cần trình duyệt): T1…T6 ở trên (AC-05 phía form, AC-10 lời hướng dẫn, AC-18 nhãn cột,
AC-19, AC-20), cộng `npm run typecheck` cho web.

Lỗi sản phẩm: không phát hiện.
