# TEST REPORT: Khu bệnh nhân — Lịch hẹn của tôi, Lịch sử khám, Hồ sơ khám bệnh (`patient-history`)

- **Verdict:** PASSED — test tự động xanh (111/111), 38/38 AC có test; OI-1 đã đóng (e786c9e). Chạy thật: không lỗi mở, còn phần UI hồ sơ khám chưa chạy thật được (2d).
- **Reviewer:** QA Engineer (session ph-qa)
- **Kịch bản:** `docs/tests/patient-history-test-plan.md` — kịch bản duyệt bởi phiên task (30/11/2026)
- **Diff đã test:** `main...feat/patient-history` = b99ac30 + 6501043 (vá hủy lịch cũ thiếu giờ/buổi) + e786c9e (V24 tạo bác sĩ/phòng mẫu — vá OI-1)

## 1. Test Summary

- **JUnit (một lệnh, DB `qa_patient_history` tạo mới):** 111 test / 12 lớp — **111 pass, 0 fail**. Lượt trước (chưa có e786c9e): 110 pass / 1 fail (OI-1).
- **Test QA mới:** 12 test integration viết vào lớp của dev `patient/PatientAreaIntegrationTest` (không tạo lớp QA riêng).
  Unit: dev đã phủ đủ nhánh của kịch bản (hạn hủy biên phút, thứ tự kiểm, flag, thay thế, DRAFT, JSON hỏng) → bảng 2b
  trỏ sang test dev, QA không viết lại.
- **Web:** `npm run typecheck` exit 0.
- **Chạy thật:** 14 luồng đạt; phần hồ sơ khám chưa chạy thật được (xem 2d).

## 2. Test Cases

Danh sách TC-01…TC-96 + ca vá 6501043 ở file kịch bản. Kết quả theo AC ở bảng 2b; lỗi ở mục 4.

## 2b. Ánh xạ AC → tầng test (38/38 AC)

PAI = `patient/PatientAreaIntegrationTest`, PAST = `booking/service/PatientAppointmentServiceTest`,
EST = `emr/service/EmrServiceTest`, PST = `pharmacy/service/PrescriptionServiceTest`. Tiền tố `qa…` = test QA thêm.

| AC | Tầng | Test | KQ |
|---|---|---|---|
| AC-01 | Thủ công | Chạy thật: menu tài khoản + thanh điều hướng | ✅ |
| AC-02 | I + Thủ công | PAI `qaAnonymous401AndEveryStaffRole403OnAllPatientEndpoints`; Chạy thật `/me/appointments` → `/login` → quay lại | ✅ |
| AC-03 | I + Thủ công | PAI `qaAnonymous401…` (6 endpoint × ADMIN/DOCTOR/RECEPTIONIST/PHARMACIST), `staffRolesAreForbidden`; Chạy thật `letan` | ✅ |
| AC-04 | U + I | PAST `myAppointmentsMapsScopeRelationRecordAndCancellable`; PAI `qaSampleAccountSeesOnlyItsScopeWithRecordFlagsAndCardFields`, `qaBookedByOnlyForPatientWebBookings…` | ✅ |
| AC-05 | I | PAI `qaSampleAccount…` (people SELF, CHILD, BOOKED_FOR), `bookForOtherThenSeeAndCancelOwnButNotOthers` | ✅ (bộ chọn nhiều người: chưa chạy thật, xem 2d) |
| AC-06 | I + Thủ công | PAI `qaPastWindowIs24MonthsButUpcomingAlwaysListed`; Chạy thật 3 tab + số đếm | ✅ |
| AC-07 | I + Thủ công | PAI `qaSampleAccount…`, `qaBookedBy…` (symptoms, channel); Chạy thật thẻ lịch | ✅ |
| AC-08 | I + Thủ công | PAI `qaSampleAccount…` (MAU24AAG); Chạy thật câu "Chưa xếp bác sĩ…" | ✅ |
| AC-09 | I | PAI `qaStatusChangedByReception…` (CHECKED_IN → không hủy được); queueNumber/checkedInAt có trong DTO | ✅ |
| AC-10 | U + I | PAST `myAppointmentsMaps…`; PAI `qaSampleAccount…` (DONE ký / chưa ký / NO_SHOW / BOOKED_FOR) | ✅ |
| AC-11 | I + Thủ công | PAI `qaSampleAccount…`, `bookForOther…`, `qaStatusChangedByReception…` (lễ tân cũng ghi `cancelled_at`); Chạy thật tab Đã hủy | ✅ |
| AC-12 | U + Thủ công | PAST `emptyAccountHasNoPeopleNoItems`; Chạy thật trạng thái trống + nút | ✅ |
| AC-13 | I + Thủ công | PAI `qaBookedBy…`; Chạy thật "Đặt lịch mới" → `/#dat-lich` | ✅ |
| AC-14 | I | PAI `qaBookedByOnlyForPatientWebBookingsAndLegacyUnmarkedIsHidden` (self/other = user, khách/lễ tân = NULL, lịch NULL ẩn) | ✅ |
| AC-15 | U + I + Thủ công | PAST `cancelExactlyAtDeadlineIsAllowed`; PAI `qaPatientCancelFreesPendingLimitAndReceptionListShowsIt`; Chạy thật hủy | ✅ |
| AC-16 | U + I | PAST `cancelOneMinuteAfterDeadlineIsTooLate`, `unassignedAppointmentUsesShiftStart`, `missingSettingFallsBackToTwoHours`, `legacyAppointmentWithoutTimeOrShiftIsTooLateNot500`; PAI `qaCancelReasonLengthTooLateSettingDefaultAndLegacyRowWithoutTime` | ✅ |
| AC-17 | U + I | PAST `notBookedIsNotCancellableBeforeDeadlineCheck`; PAI `bookForOther…` (hủy lần 2), `qaStatusChangedByReception…` | ✅ |
| AC-18 | U + I | PAST `otherAccountsAppointmentIsNotFoundEvenWhenNotCancellable`, `notFoundWhenMissing`; PAI `qaStatusChangedByReception…` (NO_SHOW/BOOKED tài khoản khác cùng body với id không tồn tại) | ✅ |
| AC-19 | I + Thủ công | PAI `bookForOther…` (rỗng), `qaCancelReason…` (201/200 ký tự, thiếu field); Chạy thật "Nhập lý do hủy", maxLength 200 | ✅ |
| AC-20 | I + Thủ công | PAI `qaStatusChangedByReception…`, `qaConcurrentPatientAndReceptionCancelOnlyOneWins` (5 vòng); Chạy thật | ✅ |
| AC-21 | I | PAI `qaSampleHistoryCountsProfilesAndOwnership` (thứ tự, labCount bỏ CANCELLED, rxItemCount/rxStatus) | ✅ |
| AC-22 | U + I | EST `historyDefaultsToFirstOwnedProfileAndEmptyAccount`; PAI `qaSampleHistory…` (profiles, BOOKED_FOR/tài khoản khác → 404) | ✅ |
| AC-23 | Thủ công | Lọc client-side — chưa chạy thật (2d); dữ liệu lọc (`specialtyId`, `visitDate`) có trong PAI `qaSampleHistory…` | ⚠️ chưa kiểm UI |
| AC-24 | I | PAI `qaSampleHistory…` (ký AAD → visitCount 4) | ✅ |
| AC-25 | I + Thủ công | PAI `qaSampleHistory…` (hồ sơ CHILD rỗng); Chạy thật tài khoản không hồ sơ | ✅ |
| AC-26 | U + I | EST `detailMapsVitalsLabsFollowUpAndBhytExpiry`; PAI `qaSampleHistory…` (bhytExpired SELF false / CHILD true) | ✅ |
| AC-27 | U + I | EST `detailMaps…`; PAI `qaSampleRecordDetailLabsPrescriptionFollowUpAndNotFound` | ✅ (UI chưa chạy thật) |
| AC-28 | U + I | EST `brokenJsonIsIgnoredNot500`; PAI `qaSampleRecordDetail…` (MAU24AAC không lab/đơn/lời dặn/sinh hiệu) | ✅ |
| AC-29 | U + I | EST `flagHighLowNormalOrNull`; PAI `qaSampleRecordDetail…` (WBC HIGH, PLT LOW, HGB NORMAL, Nhóm máu null, CRP chỉ ref_high HIGH) | ✅ |
| AC-30 | U + I | EST `detailMaps…`; PAI `qaSampleRecordDetail…` (lab CANCELLED không hiện) | ✅ |
| AC-31 | U + I | EST `labFileInlineOnlyForImagesAndPdf`, `labFileOfOtherAppointmentOrWithoutKeyIsFileNotFound`; PAI `qaLabFileHeadersTypesAndAccess` | ✅ |
| AC-32 | U + I | PST `approvedSubstituteReplacesDrugPendingAndRejectedKeepOriginal`; PAI `qaSampleRecordDetail…` | ✅ |
| AC-33 | U | PST `draftIsTreatedAsNoPrescription` | ✅ |
| AC-34 | U + I | EST `followUpWithBookingShowsCodeAndPastDateCannotBook`; PAI `qaSampleRecordDetail…` (hồ sơ khác cùng ngày không tính) | ✅ |
| AC-35 | U + I + Thủ công | EST `unsignedRecordIsNotFound`, `otherAccountsRecordIsSameNotFound`; PAI `qaSampleRecordDetail…`; Chạy thật `/me/records/999999` | ✅ |
| AC-36 | I | PAI `qaSampleRecordDetail…` (PUT → 404/405, dữ liệu không đổi) | ✅ |
| AC-37 | Thủ công | Chạy thật 360px trang Lịch hẹn | ⚠️ một phần (bảng xét nghiệm/đơn thuốc chưa kiểm) |
| AC-38 | I | PAI `migrationsAddColumnsAndMockPatientAccountOnly`, `qaMigrationV24SampleIsCompleteAndIdempotent` (DB mới) | ✅ (OI-1 đóng) |

## 2c. Output thật của test runner

Lệnh (một lần, gồm cả unit và integration; trước đó `qa_db.py drop patient-history` để DB tạo mới):

```
(set -a; . ./.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url patient-history 2>/dev/null)"; cd backend && ./mvnw -q test -Dtest='PatientAreaIntegrationTest,WebBookingIntegrationTest,AppointmentIntegrationTest,ReceptionDeskIntegrationTest,DoctorRequestIntegrationTest,AppointmentServiceTest,PatientAppointmentServiceTest,ReceptionDeskServiceTest,DoctorRequestServiceTest,PatientServiceTest,EmrServiceTest,PrescriptionServiceTest')
```

```
Database: jdbc:postgresql://localhost:5435/qa_patient_history (PostgreSQL 16.16)
Successfully validated 25 migrations (execution time 00:00.085s)
Current version of schema "public": << Empty Schema >>
Successfully applied 25 migrations to schema "public", now at version v24 (execution time 00:01.245s)
Tests run: 15, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 9.862 s -- in vn.medischedule.patient.PatientAreaIntegrationTest
Tests run: 15, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 11.41 s -- in vn.medischedule.booking.WebBookingIntegrationTest
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 20.62 s -- in vn.medischedule.booking.AppointmentIntegrationTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 3.775 s -- in vn.medischedule.booking.ReceptionDeskIntegrationTest
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 4.817 s -- in vn.medischedule.booking.DoctorRequestIntegrationTest
Tests run: 22, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.645 s -- in vn.medischedule.booking.service.AppointmentServiceTest
Tests run: 12, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.276 s -- in vn.medischedule.booking.service.PatientAppointmentServiceTest
Tests run: 10, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.259 s -- in vn.medischedule.booking.service.ReceptionDeskServiceTest
Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.218 s -- in vn.medischedule.booking.service.DoctorRequestServiceTest
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.108 s -- in vn.medischedule.patient.service.PatientServiceTest
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.727 s -- in vn.medischedule.emr.service.EmrServiceTest
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.090 s -- in vn.medischedule.pharmacy.service.PrescriptionServiceTest
exit=0
```

Xác nhận OI-1 trên DB mới: `MAU24AAA…AAD` có bác sĩ + STT 1; `MAU24AAG` chưa xếp bác sĩ, `MAU24AAH` có bác sĩ.

Lịch sử: lượt 1 có 4 đỏ — 3 do lịch mẫu `MAU24AAG` trên `qa_patient_history` cũ bị hủy tay (không phải lỗi code; `setUp`
nay đưa AAG/AAH về BOOKED), 1 là OI-1. Lượt 2 (trước e786c9e): 110 pass / 1 fail (OI-1).

## 2d. Chạy thật

Backend đang chạy sẵn :8085 (DB dev `localhost:5435/medischedule`, đã kiểm `DB_URL` trong `.env`, Flyway V24) + web :5175,
trình duyệt dựng sẵn. Tài khoản: `benhnhan` (seed dev), `letan`.

| AC | Luồng | KQ |
|---|---|---|
| AC-02 | Chưa đăng nhập mở `/me/appointments` → `/login` → đăng nhập → về `/me/appointments` | Đạt |
| AC-01 | Menu "Tài khoản" có "Lịch hẹn của tôi", "Lịch sử khám" (bấm → `/me/history`); `/me` → `/me/appointments`; thanh điều hướng 2 mục | Đạt |
| AC-12 | Tài khoản không lịch: "Chưa có lịch hẹn sắp tới" + "Đặt lịch khám"; Lịch sử: "Tài khoản chưa có hồ sơ khám nào" + nút | Đạt |
| AC-13 | "Đặt lịch mới" → `/#dat-lich`, form ở đầu khung nhìn | Đạt |
| AC-07/08 | Đặt hộ 2 lịch buổi Tối (17:30) → thẻ: thứ/ngày/tháng, mã lịch, kênh + ngày đặt, chuyên khoa, "Chưa xếp bác sĩ…", người khám "(Đặt hộ)", triệu chứng | Đạt |
| AC-16 | Dòng "Tự hủy được đến 15:30 ngày 02/12/2026" (= 17:30 − 2 giờ) | Đạt |
| AC-19 | Chọn "Khác" để trống → "Nhập lý do hủy", ô nhập max 200 (ảnh: hộp hủy) | Đạt |
| AC-15/11 | Hủy "Bận việc đột xuất" → Sắp tới 1, Đã hủy 1; dòng "Lý do hủy: … · Hủy ngày 30/11/2026" | Đạt |
| AC-20 | Mở hộp hủy, lễ tân hủy qua API, bấm xác nhận → thông báo "Lịch đã thay đổi trạng thái, vui lòng tải lại", hộp đóng, danh sách tải lại | Đạt |
| AC-35 | `/me/records/999999` → "Không tìm thấy hồ sơ khám" + "Về Lịch sử khám" | Đạt |
| AC-37 | 360×800 trang Lịch hẹn: không cuộn ngang (scrollWidth 360), nút cao 46px | Đạt (một phần) |
| AC-03 | `letan` mở `/me/appointments` → bị đưa về `/admin/bookings`, không thấy giao diện bệnh nhân | Đạt |
| Hồi quy | `/api/reception/appointments` (danh sách `/admin/bookings`) thấy cả lịch bệnh nhân tự hủy (lý do của bệnh nhân) và lịch lễ tân hủy | Đạt |
| typecheck | `npm run typecheck` | exit 0 |

**Chưa kiểm được (để phiên task / user kiểm):** trang Lịch sử khám có dữ liệu (nhóm theo năm, lọc chuyên khoa/năm — AC-21,
AC-23, AC-26 UI), trang Hồ sơ khám (thứ tự mục, bảng chỉ số "Cao/Thấp/Bình thường", "Chờ kết quả", thuốc "thay thế", nút
"Đặt lịch tái khám", không nút sửa — AC-27…AC-36 UI), bộ chọn nhiều hồ sơ (AC-05), bảng cuộn ngang ở 360px (AC-37), mở file
kết quả (AC-31 UI). Lý do: tài khoản mẫu V24 `benhnhan.mau@example.com` có mật khẩu ngẫu nhiên; QA đặt lại `password_hash`
trên DB dev bị chặn quyền. Cách mở: user/phiên task chạy (DB dev):
`UPDATE users SET password_hash = (SELECT password_hash FROM users WHERE username='benhnhan') WHERE email='benhnhan.mau@example.com';`
rồi đăng nhập `benhnhan.mau@example.com` / `demo@123` — phần backend của các AC này đã có test integration xanh.

Dữ liệu QA để lại trên DB dev: 2 lịch đã hủy `B3AWBAUL`, `9JR2VTJ2` (người "QA Người Thân Chạy Thật", SĐT 0977000899) của
tài khoản `benhnhan`.

## 3. Regression Check

- Đặt lịch web 3 kênh (`WebBookingIntegrationTest`, `AppointmentServiceTest`) + `booked_by_user_id` đúng theo kênh.
- Hủy của lễ tân vẫn cho CHECKED_IN, không áp hạn giờ, nay ghi `cancelled_at` (`ReceptionDeskServiceTest`,
  `ReceptionDeskIntegrationTest`, `AppointmentIntegrationTest`, PAI `qaStatusChangedByReception…`).
- `/admin/bookings`, hàng đợi (`ReceptionDeskIntegrationTest`), giới hạn lịch chờ (`thirdPendingForPhoneIsRejected`,
  PAI `qaPatientCancelFreesPendingLimit…`), yêu cầu đặt bác sĩ (`DoctorRequest*Test`, `Draft` đổi).
- Race hủy bệnh nhân / lễ tân: 5/5 vòng đúng một bên thắng.

## 4. Open Issues (không còn lỗi mở)

- [x] **OI-1 (AC-38, mức thấp — chỉ dữ liệu mẫu) — ĐÃ ĐÓNG bởi e786c9e, test xanh trên DB mới:** `V24__patient_history_mock.sql` chọn bác sĩ/phòng bằng
  `staff JOIN room` lúc migration chạy. Trên DB mới (CI, `qa_*`, clone mới) Flyway chạy V24 **trước** repeatable
  `db/seed/R__seed_dev_data.sql` nên chưa có staff/room → mọi lượt mẫu không có bác sĩ, phòng, STT; cả 2 lịch "Sắp tới"
  đều chưa xếp bác sĩ (AC-38 cần một chưa xếp, một có bác sĩ). Trên DB dev (đã có staff từ trước) dữ liệu đủ.
  Tái hiện: `qa_patient_history` → `SELECT count(*) FROM appointment WHERE booking_code LIKE 'MAU24%' AND doctor_id IS NOT NULL` = 0;
  test đỏ: `PatientAreaIntegrationTest#qaMigrationV24SampleIsCompleteAndIdempotent` (dòng `status = 'BOOKED' AND doctor_id IS NULL` = 2, cần 1).
  Hướng sửa do dev chọn (V24 chưa lên `main` nên sửa được): V24 tự tạo bác sĩ/phòng mẫu khi chưa có, hoặc dời dữ liệu mẫu
  sang chỗ chạy sau seed.
- Ghi chú (không phải lỗi): `GET /api/reception/appointments?q=<mã lịch>` không có `from/to` không trả lịch ngày mai — đúng
  hành vi lọc ngày mặc định có sẵn, không thuộc task.
