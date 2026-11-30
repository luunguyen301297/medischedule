# TEST REPORT: Bệnh nhân tự đổi lịch hẹn (`patient-reschedule`)

- **Verdict:** PASSED — test tự động xanh (123/123), 16/16 AC có test, Chạy thật không có lỗi mở. Còn phần chạy thật cần
  bác sĩ có lịch trực trên DB dev (đổi sang bác sĩ, cảnh báo bác sĩ không còn khám/đã kín — ca vá e85b4b5) chưa kiểm được: xem 2d.
- **Reviewer:** QA Engineer (session ph-qa)
- **Kịch bản:** `docs/tests/patient-reschedule-test-plan.md` — kịch bản duyệt bởi phiên task (30/11/2026)
- **Diff đã test:** `main...feat/patient-reschedule` = d20384a + e85b4b5 (vá `RescheduleDialog` + `sameSchedule` bác sĩ không hợp lệ)

## 1. Test Summary

- **JUnit (một lệnh, DB `qa_patient_reschedule`):** 123 test / 11 lớp — **123 pass, 0 fail**.
- **Test QA mới:** 7 test integration viết vào lớp của dev `booking/PatientRescheduleIntegrationTest`. Unit: dev đã phủ đủ
  nhánh (`PatientRescheduleServiceTest`, 16 test: thứ tự kiểm, hạn biên phút, trùng lịch, có ↔ không bác sĩ, giới hạn ngày
  loại trừ chính lịch, lỗi không tính lần đổi, cờ danh sách) → bảng 2b trỏ sang test dev.
- **Web:** `npm run typecheck` exit 0.

## 2b. Ánh xạ AC → tầng test (16/16 AC)

PRI = `booking/PatientRescheduleIntegrationTest`, PRST = `booking/service/PatientRescheduleServiceTest`. Tiền tố `qa…` = test QA.

| AC | Tầng | Test | KQ |
|---|---|---|---|
| AC-01 | U + I + Thủ công | PRST `listMarksReschedulableByCountAndDeadline`; PRI `qaListFlagsAndAnonymousAndEveryStaffRoleRejected`, `rescheduleKeepsCodeFreesOldSlotAndListShowsCount` | ✅ |
| AC-02 | U + I | PRST `limitBeforeDeadline`; PRI `rescheduleKeeps…` (lần 3 → `RESCHEDULE_LIMIT`) | ✅ |
| AC-03 | U + I | PRST `exactlyAtDeadlineIsAllowed`, `deadlineOfCurrentAppointmentBeforeSameSchedule`; PRI `qaTooLateUsesSettingAndLegacyRowWithoutTimeIs409` (setting 500 giờ; lịch cũ thiếu giờ + buổi → 409 không 500) | ✅ |
| AC-04 | U + I | PRST `missingIsNotFound`, `otherAccountIsNotFoundBeforeAnyOtherCheck`, `notBookedBeforeLimit`; PRI `failuresDoNotCount…`, `qaScopeStatusBookedForAndReceptionBookedOwnProfile`, `qaListFlags…` (401, 403 ×4 vai trò) | ✅ |
| AC-05 | Thủ công | Chạy thật — TC-15 (đi lại với UI lần 2) | ✅ |
| AC-06 | U + I | PRST `doctorToOtherDoctorGetsEarliestFreeSlotKeepsCodeAndCounts`, `unassignedToDoctorIsDesignated`; PRI `rescheduleKeeps…` | ✅ |
| AC-07 | U + I | PRST `doctorToUnassignedClearsShiftDoctorTimeAndDesignation`; PRI `rescheduleKeeps…` | ✅ |
| AC-08 | I | PRI `rescheduleKeeps…` (mã, kênh, triệu chứng giữ; giờ cũ khách đặt lại được) | ✅ |
| AC-09 | U + I + Thủ công | PRST `sameDoctorSameDayAndShiftIsRejectedAndNotCounted`, `unassignedSameSpecialtyIsSameButDoctorToUnassignedIsNot`; PRI `failuresDoNotCount…` (API); UI lần 2 khóa ô buổi của lịch hiện tại (Chạy thật) | ✅ |
| AC-10 | U + I | PRST `doctorFullOrInvalidDateKeepsAppointmentAndCount`; PRI `qaInvalidNewScheduleKeepsAppointmentAndCount` (hôm qua, +7 ngày, buổi không có, chuyên khoa không hoạt động, bác sĩ không làm buổi, thiếu ngày) | ✅ |
| AC-11 | U + I | PRST `doctorFullOrInvalidDate…`; PRI `failuresDoNotCount…` (`DOCTOR_FULL`, count 0) | ✅ |
| AC-12 | U + I | PRST `perDayLimitExcludesThisAppointment`; PRI `qaPerDayLimitOnNewDateButNotAgainstItself` | ✅ |
| AC-13 | I | PRI `qaConcurrentRescheduleAndGuestBookingNeverDoubleBookLastSlot` (3 vòng, đúng một bên được giờ cuối, không trùng giờ, bên thua không tính lần đổi) | ✅ |
| AC-14 | I + Thủ công | PRI `qaScopeStatus…` (lễ tân hủy trước → 409, giữ lý do; CHECKED_IN → 409); Chạy thật | ✅ |
| AC-15 | I + Thủ công | PRI `rescheduleKeeps…` (`rescheduleCount` ở `/api/reception/appointments`), `qaReceptionListAndQueueFollowNewSchedule` (không còn ở ngày cũ; đổi sang hôm nay → check-in vào hàng đợi buổi mới) | ✅ |
| AC-16 | Thủ công | Chạy thật 375px — TC-35 | ✅ |

Hồi quy (spec §4, TL item 2 — không sửa assertion): `WebBookingIntegrationTest` (16), `AppointmentIntegrationTest` (5),
`AppointmentServiceTest` (24), `ReceptionDeskIntegrationTest` (3) + `ReceptionDeskServiceTest` (10), `DoctorRequest*` (5 + 8),
`PatientAreaIntegrationTest` (15, hủy của bệnh nhân) + `PatientAppointmentServiceTest` (12) — tất cả xanh.

## 2c. Output thật của test runner

```
(set -a; . ./.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url patient-reschedule 2>/dev/null)"; cd backend && ./mvnw -q test -Dtest='PatientRescheduleIntegrationTest,PatientAreaIntegrationTest,WebBookingIntegrationTest,AppointmentIntegrationTest,ReceptionDeskIntegrationTest,DoctorRequestIntegrationTest,PatientRescheduleServiceTest,PatientAppointmentServiceTest,AppointmentServiceTest,ReceptionDeskServiceTest,DoctorRequestServiceTest')
```

```
DB_URL=jdbc:postgresql://localhost:5435/qa_patient_reschedule
Successfully validated 26 migrations (execution time 00:00.246s)
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 7.956 s -- in vn.medischedule.booking.PatientRescheduleIntegrationTest
Tests run: 15, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 9.792 s -- in vn.medischedule.patient.PatientAreaIntegrationTest
Tests run: 16, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 11.44 s -- in vn.medischedule.booking.WebBookingIntegrationTest
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 39.87 s -- in vn.medischedule.booking.AppointmentIntegrationTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 3.716 s -- in vn.medischedule.booking.ReceptionDeskIntegrationTest
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 9.335 s -- in vn.medischedule.booking.DoctorRequestIntegrationTest
Tests run: 16, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.138 s -- in vn.medischedule.booking.service.PatientRescheduleServiceTest
Tests run: 12, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.281 s -- in vn.medischedule.booking.service.PatientAppointmentServiceTest
Tests run: 24, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.806 s -- in vn.medischedule.booking.service.AppointmentServiceTest
Tests run: 10, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.287 s -- in vn.medischedule.booking.service.ReceptionDeskServiceTest
Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.228 s -- in vn.medischedule.booking.service.DoctorRequestServiceTest
exit=0
```

(Dòng `Tests run:` lấy từ `backend/target/surefire-reports/*.txt` của đúng lần chạy 11:25 — `-q` không in tóm tắt khi xanh.)

## 2d. Chạy thật

Backend :8085 chạy nhánh `feat/patient-reschedule` (user khởi động lại; DB dev `localhost:5435/medischedule`, nhánh không có
migration mới) + web :5175, trình duyệt dựng sẵn của app.

**Tài khoản đã đăng nhập trên trình duyệt của app:** `benhnhan` (Phạm Ngọc Anh, vai trò Bệnh nhân, tài khoản demo seed
`R__seed_dev_data.sql`) cho mọi luồng khu bệnh nhân. Luồng lễ tân: lấy token `letan` (seed, vai trò Lễ tân) qua
`/api/auth/login` ngay trong trình duyệt đó — dùng để hủy lịch qua API (AC-14) và tạm đặt vào `localStorage` để xem
`/admin/bookings` (AC-15), xong trả lại token `benhnhan`. Không dùng tài khoản quản trị.

| AC / TC | Luồng | KQ |
|---|---|---|
| AC-01 / TC-03 | (Đi lại sau cập nhật UI 30/11) Đặt hộ `JK4EZUSB` (02/12 Tối) → "Đổi lịch" và "Hủy lịch" cùng một hàng (cùng `top`), cả hai bấm được; dòng phụ "Tự đổi, hủy được đến 15:30 ngày 02/12/2026" (= 17:30 − 2 giờ); không còn dòng "Còn N lần đổi lịch" | Đạt |
| AC-05 / TC-15 (UI lần 1) | Bấm "Đổi lịch" → hộp: mã lịch, ngày, buổi, "Chưa xếp bác sĩ · Cơ xương khớp · người khám (Đặt hộ)"; chọn chuyên khoa, ngày 30/11 → 06/12 (7 ngày), buổi, bác sĩ (không bắt buộc); mặc định = lịch hiện tại | Đạt (thay bằng dòng UI lần 2) |
| AC-05 / TC-15 (UI lần 2, desktop) | `JK4EZUSB` (02/12 Tối): hộp căn giữa (cách trên 44px / dưới 44px, trái = phải 232px); thân hộp `overflow-y: auto`, cao 548 < nội dung 595 → tự cuộn, tiêu đề + nút "Giữ lịch cũ"/"Xác nhận đổi" luôn hiện; dải 7 ô ngày Hôm nay 30/11 → CN 06/12; ô 02/12 (lịch hiện tại) `is-current`, viền đứt khi không chọn, vẫn chọn được; 3 ô buổi, không chọn sẵn; ngày 02/12: ô "Tối" khóa + "Lịch hiện tại"; hôm nay 11:33: ô "Sáng 07:00 – 11:30" khóa; bấm xác nhận chưa chọn buổi → "Chọn buổi khám"; chọn 02/12 + Chiều → "Đã đổi lịch JK4EZUSB: Thứ Tư 02/12/2026 · buổi chiều…", thẻ cập nhật, hạn mới 11:00 02/12 | Đạt |
| AC-09 (UI lần 1) | Không đổi gì → "Xác nhận đổi" → "Lịch mới trùng lịch hiện tại", hộp không đóng, số lần đổi không tăng | Đạt |
| AC-09 (UI lần 2) | Ô buổi của lịch hiện tại bị khóa ở đúng ngày đó → không gửi được yêu cầu trùng từ UI (server vẫn trả `SAME_SCHEDULE` nếu gọi API — PRI). Hệ quả cố ý theo user: không đổi riêng bác sĩ mà giữ nguyên ngày + buổi | Đạt |
| AC-07/08 / TC-19 | Đổi sang 02/12 buổi Chiều → "Đã đổi lịch Z7M7VRN6: Thứ Tư 02/12/2026 · buổi chiều, phòng khám xếp bác sĩ khi bạn check-in"; thẻ cập nhật không F5, giữ mã, người khám, triệu chứng; hạn đổi/hủy theo mốc mới (11:00 02/12) | Đạt |
| AC-02 / TC-06 | Đổi lần 2 sang Da liễu → (sau cập nhật UI) "Đổi lịch" `disabled`, "Hủy lịch" vẫn bấm được, cùng hàng; dòng phụ "Đã đổi lịch 2 lần, không đổi thêm được; muốn đổi vui lòng hủy và đặt lịch mới." | Đạt |
| AC-03 / TC-09 | Đặt hộ `X76N2R7L` hôm nay buổi Chiều 13:00 lúc 11:30 (quá mốc 11:00) → (sau cập nhật UI) cả hai nút `disabled`, cùng hàng; dòng phụ "Chỉ đổi, hủy được trước giờ hẹn 2 giờ. Vui lòng gọi phòng khám." | Đạt |
| AC-16 (thẻ) | Sau cập nhật UI, 375px: ba thẻ đều có hai nút cùng hàng, cao 46px, `scrollWidth` 375 | Đạt |
| AC-16 (UI lần 2, 375×812) | Hộp `JK4EZUSB`: trái 8 → phải 367, trên 44 → dưới 768 (giữa màn hình); thân hộp cuộn dọc (592 < 673), không cuộn ngang (`scrollWidth` thân = 311 = `clientWidth`, trang 375); 7 ô ngày nằm gọn (ô cuối kết thúc ở 339px); ô ngày 79px, ô buổi 80px, nút 46px; tiêu đề (top 64) và nút (bottom 748) trong màn hình | Đạt |
| AC-16 / TC-35 (UI lần 1) | 375×812, hộp đổi lịch `XEW7QG6Y`: 4 ô chọn một cột (cùng left 32, rộng 311), ô chọn và nút cao 46px, `scrollWidth` 375 = viewport | Đạt |
| AC-14 / TC-30 | Hộp đổi lịch đang mở, lễ tân hủy `XEW7QG6Y` qua API, bấm xác nhận → "Lịch đã thay đổi trạng thái, vui lòng tải lại", hộp đóng, danh sách tải lại | Đạt |
| AC-15 / TC-34 | `letan` → `/admin/bookings` lọc 30/11–02/12: dòng `Z7M7VRN6` ở 02/12 Chiều, Da liễu, "Đã đổi lịch 2 lần"; lịch chưa đổi không có nhãn | Đạt |
| typecheck | `npm run typecheck` | exit 0 |

**Chưa kiểm được trên app:** đổi sang một bác sĩ (AC-06 UI: xếp giờ sớm nhất, thông báo có giờ + bác sĩ), cảnh báo khi bác sĩ
hiện tại không còn khám/đã kín ở ngày-buổi đang chọn và chỉ cho xác nhận khi đã chọn rõ (ca vá e85b4b5), lỗi "Bác sĩ đã kín
lịch" trong hộp (TC-31). Lý do: DB dev không có bác sĩ nào được phân ca trong 7 ngày tới (`/api/public/booking/doctors` rỗng
cho mọi ngày/buổi/chuyên khoa), phân ca chỉ ADMIN làm được. Phần backend của các ca này đã có test tự động xanh
(`rescheduleKeeps…`, `failuresDoNotCount…`, `qaConcurrent…`, PRST `doctorTo…`, `sameSchedule…` có bác sĩ không hợp lệ).
Muốn kiểm: admin phân ca cho một bác sĩ ở `/admin/work-schedule` trong 7 ngày tới rồi QA đi lại.

**Ghi chú (ngoài task):** ở 375px thanh điều hướng đầu trang cắt chữ "Đặt lịch khá…" (header dùng chung từ commit 3ba3634,
không thuộc diff này).

**Dữ liệu QA để lại trên DB dev** (tài khoản `benhnhan`, đặt hộ, SĐT `097700089x`):
- `Z7M7VRN6` — Đã đặt, 02/12 Chiều, Da liễu, đã đổi 2 lần.
- `X76N2R7L` — Đã đặt, 30/11 Chiều (hôm nay), Cơ xương khớp.
- `JK4EZUSB` — Đã đặt, 02/12 Tối, Cơ xương khớp (kiểm lại thẻ sau cập nhật UI).
- `XEW7QG6Y` — Đã hủy bởi lễ tân ("Lễ tân hủy (QA chạy thật đổi lịch)").
- Từ task trước: `B3AWBAUL`, `9JR2VTJ2` (đã hủy).

## 3. Regression Check

Xem cuối 2b — mọi lớp hồi quy theo spec §4 xanh, không sửa assertion.

## 4. Open Issues

- Chưa có lỗi mở từ test tự động.
