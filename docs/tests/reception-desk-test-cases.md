# TEST REPORT: Màn Lễ tân — Tiếp đón check-in, khách vãng lai, hàng đợi và xử lý yêu cầu đặt bác sĩ (`reception-desk`)

- **Verdict:** PASSED (Kịch bản tự duyệt theo checklist §3.4 — 2026-11-28)
- **Reviewer:** QA Engineer

## 1. Test Summary

- **Total:** 24 test cases (ánh xạ 24/24 AC) + 116 JUnit tests (Unit + Integration) | **Passed:** 100% | **Failed:** 0
- **Cổng kịch bản 5 mục:** ĐẠT 5/5 (đủ 24 AC, logic BE/race/migration/quyền đều có UT/IT tự động, HTTP `MockMvc` chạy thật không `@Transactional` trên DB tạm `qa_reception_desk`).

## 2. Test Cases

| ID | Scenario | Expected | Actual | Status |
|---|---|---|---|---|
| TC-01 | Đăng nhập `letan` → mở `/admin/reception`, kiểm 3 tab + huy hiệu số yêu cầu chờ từ hôm nay trở đi | Hiện đủ 3 tab, huy hiệu khớp API `pending-count` và tự giảm khi xử lý | Hiển thị đúng 3 tab + huy hiệu tự cập nhật | ✅ |
| TC-02 | Tài khoản `bacsi`, `benhnhan` và ẩn danh gọi `/api/reception/queue`, `/walk-in`, `/doctor-requests` | Trả 403 (`bacsi`/`benhnhan`) và 401 (ẩn danh); `letan` trả 200/201 | Khớp 403 / 401 / 200 | ✅ |
| TC-03 | Lọc danh sách tiếp đón hôm nay theo `workShiftId`, bác sĩ, trạng thái, từ khóa và hiện Tag Dị ứng | Danh sách trả đúng ca làm việc, hiện `Dị ứng: Penicillin` | Khớp 100% | ✅ |
| TC-04 | Check-in lịch hôm nay đã có bác sĩ | Chuyển `CHECKED_IN`, lưu `checkedInAt`, cấp `queueNumber` tuần tự từ 1 | `CHECKED_IN`, STT `#5` sau `#4` | ✅ |
| TC-05 | Check-in lịch chưa chỉ định bác sĩ: chọn bác sĩ trực + slot trống (kể cả slot đang diễn ra cuối ca) | Gán bác sĩ/ca/phòng/giờ, `designated = false`, chuyển `CHECKED_IN` + cấp STT | STT `#1`, `designated = false` | ✅ |
| TC-06 | Check-in lịch ngày mai, lịch `NO_SHOW` hoặc buổi đã kết thúc | Từ chối `NOT_TODAY`, `NOT_CHECKIN_ELIGIBLE`, `SHIFT_ENDED` | Chặn đúng mã lỗi 400/409 | ✅ |
| TC-07 | Hai người đặt/gán trùng một slot giờ của bác sĩ | Chặn 409 `SLOT_TAKEN` qua `uq_appointment_doctor_slot` | 409 `SLOT_TAKEN` | ✅ |
| TC-08 | Hai lượt check-in liên tiếp cùng ca khám của một bác sĩ | Khóa dòng `shift` + `uq_appointment_shift_queue` cấp STT `#1`, `#2` không trùng | STT `#1`, `#2` tuần tự | ✅ |
| TC-09 | Tiếp nhận khách vãng lai (`WALK_IN`) tạo hồ sơ người thân mới cùng SĐT + kiểm cờ cảnh báo cuối ca (`11:29:30`) | Cấp STT `#2` ở `CHECKED_IN`, không đè hồ sơ cũ, không khóa slot online; `endingSoon = true` | Mã BN mới độc lập, `endingSoon = true` (`1 phút`) | ✅ |
| TC-10 | Tiếp nhận khách vãng lai khi SĐT đã có ≥ 2 lịch `BOOKED` | Vẫn cho phép tạo `WALK_IN` thành công | Tạo thành công STT `#8` | ✅ |
| TC-11 | Cập nhật CCCD, BHYT (không ép mức hưởng), địa chỉ, dị ứng khi check-in / sửa nhanh hồ sơ | Lưu thành công, giữ nguyên `ownerUserId` & `relation`; UI cảnh báo thẻ BHYT hết hạn | Khớp 100% | ✅ |
| TC-12 | Nhập trùng CCCD của hồ sơ khác hoặc sai mức hưởng BHYT (`70%`) | Trả 409 `NATIONAL_ID_EXISTS` (trước khi flush), 400 `BHYT_RATE_INVALID` | 409 `NATIONAL_ID_EXISTS`, 400 `BHYT_RATE_INVALID` | ✅ |
| TC-13 | Đánh dấu `NO_SHOW` khi đã tới giờ hẹn hoặc buổi khám đã bắt đầu | Chuyển sang `NO_SHOW` | `status = NO_SHOW` | ✅ |
| TC-14 | Đánh dấu `NO_SHOW` trước giờ hẹn hoặc cho lịch ngày mai | Chặn 400 `TOO_EARLY_FOR_NOSHOW` | 400 `TOO_EARLY_FOR_NOSHOW` | ✅ |
| TC-15 | Bệnh nhân đang `CHECKED_IN` xin về giữa chừng (`POST /cancel`) | Chuyển sang `CANCELLED`, lưu lý do, rút khỏi hàng đợi; chặn nếu đã `IN_PROGRESS` | 200 `CANCELLED` / 409 khi `IN_PROGRESS` | ✅ |
| TC-16 | Xem bảng Hàng đợi phòng khám (`GET /api/reception/queue`) | Hiện đúng tên phòng thực tế của ca, STT tăng dần, Tag Dị ứng, `waitedMinutes` theo giờ server | Hiện đúng phòng `P999`, `waitedMinutes = 35` | ✅ |
| TC-17 | Bệnh nhân `CHECKED_IN` chờ > 30 phút (`queue.wait_warning_minutes`) | Bật `waitWarning = true` kèm số phút chờ | `waitWarning = true` | ✅ |
| TC-18 | Mở tab "Hàng đợi phòng khám" kiểm tra vùng nút thao tác | Chỉ có nút `Đổi BS`, `Hồ sơ`, `Xin về` cho `CHECKED_IN`; không có nút `Gọi khám` / `Hoàn tất` | View-only chuẩn xác, không có nút Bác sĩ | ✅ |
| TC-19 | Đổi bác sĩ cùng buổi cho bệnh nhân đang `CHECKED_IN` sang bác sĩ B | Chuyển sang ca & phòng bác sĩ B, nhận STT `MAX + 1` cuối hàng bác sĩ B, giải phóng slot cũ | Chuyển bác sĩ B, STT `#1` / `#7` | ✅ |
| TC-20 | Đổi bác sĩ trùng bác sĩ hiện tại hoặc cho ca đã `IN_PROGRESS` | Chặn 400 `SAME_DOCTOR` / 409 `NOT_REASSIGNABLE` | 400 `SAME_DOCTOR` | ✅ |
| TC-21 | Xem danh sách `doctor_request` lọc theo trạng thái và từ khóa | Hiện đúng thông tin khách, bác sĩ yêu cầu, triệu chứng, mã lịch/lý do từ chối | Hiển thị đúng trên API & Chrome | ✅ |
| TC-22 | Xếp lịch từ `doctor_request` (kể cả đổi sang bác sĩ B đang trực) rồi hủy lịch hẹn vừa tạo | Tạo lịch `BOOKED` (`designated = true`), yêu cầu sang `SCHEDULED` và giữ nguyên `SCHEDULED` sau khi hủy lịch | Giữ nguyên `SCHEDULED` sau khi hủy lịch | ✅ |
| TC-23 | Xếp lịch từ `doctor_request` khi đã xử lý trước đó hoặc quá trần lịch chờ / trùng giờ | Chặn 409 `REQUEST_ALREADY_HANDLED` / `TOO_MANY_PENDING` / `SLOT_TAKEN` | 409 `REQUEST_ALREADY_HANDLED` | ✅ |
| TC-24 | Từ chối `doctor_request` kèm lý do bắt buộc | Chuyển sang `REJECTED`, lưu `rejectReason` | 200 `REJECTED` | ✅ |

## 2b. Ánh xạ AC → tầng test (24/24 AC)

| AC | Tầng test | File spec | TC liên quan |
|---|---|---|---|
| AC-01 | Integration + Thủ công | `ReceptionDeskIntegrationTest#noShowAndDoctorRequestScheduleAndRejectFlow` + Chrome UI | TC-01 |
| AC-02 | Integration | `ReceptionDeskIntegrationTest#roleAccessControlBlocksDoctorAndPatientOnAllReceptionDeskEndpoints` | TC-02 |
| AC-03 | Integration | `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow` | TC-03 |
| AC-04 | Unit | `ReceptionDeskServiceTest#checkInAssignedAppointmentLocksShiftAndAssignsNextQueueNumber` | TC-04 |
| AC-05 | Integration + Unit | `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow`, `ReceptionDeskServiceTest` | TC-05 |
| AC-06 | Integration + Unit | `ReceptionDeskIntegrationTest#noShowAndDoctorRequestScheduleAndRejectFlow`, `ReceptionDeskServiceTest` | TC-06 |
| AC-07 | Integration | `AppointmentIntegrationTest#receptionistBooksNewPatientThenSlotIsTakenAndListed` | TC-07 |
| AC-08 | Integration | `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow` | TC-08 |
| AC-09 | Integration + Unit | `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow`, `ReceptionDeskServiceTest#shiftDoctorsKeepsEndingSoonWarningInFinalSecondsBeforeShiftEnds` | TC-09 |
| AC-10 | Unit | `ReceptionDeskServiceTest#walkInBypassesPendingLimitAndSlotCapAndCreatesCheckedIn` | TC-10 |
| AC-11 | Integration + Unit | `PatientServiceTest#receptionUpdatePreservesOwnerAndValidatesNationalIdAndBhyt`, `ReceptionDeskIntegrationTest` | TC-11 |
| AC-12 | Integration + Unit | `PatientServiceTest#receptionUpdatePreservesOwnerAndValidatesNationalIdAndBhyt`, `ReceptionDeskIntegrationTest` | TC-12 |
| AC-13 | Integration + Unit | `ReceptionDeskIntegrationTest#noShowAndDoctorRequestScheduleAndRejectFlow`, `ReceptionDeskServiceTest` | TC-13 |
| AC-14 | Unit | `ReceptionDeskServiceTest#markNoShowEnforcesStartTimeAndShiftStartThresholds` | TC-14 |
| AC-15 | Integration + Unit | `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow`, `ReceptionDeskServiceTest` | TC-15 |
| AC-16 | Integration + Unit | `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow`, `ReceptionDeskServiceTest` | TC-16 |
| AC-17 | Integration + Unit | `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow`, `ReceptionDeskServiceTest` | TC-17 |
| AC-18 | Thủ công | Chrome UI `/admin/reception` → Tab "Hàng đợi phòng khám" | TC-18 |
| AC-19 | Integration + Unit | `ReceptionDeskIntegrationTest#checkInWalkInQueueReassignAndLeaveMidWaitEndToEndFlow`, `ReceptionDeskServiceTest` | TC-19 |
| AC-20 | Unit | `ReceptionDeskServiceTest#reassignDoctorMovesCheckedInPatientToEndOfTargetQueue` | TC-20 |
| AC-21 | Integration | `ReceptionDeskIntegrationTest#noShowAndDoctorRequestScheduleAndRejectFlow` | TC-21 |
| AC-22 | Integration + Unit | `ReceptionDeskIntegrationTest#noShowAndDoctorRequestScheduleAndRejectFlow`, `ReceptionDeskServiceTest` | TC-22 |
| AC-23 | Unit + Integration | `ReceptionDeskServiceTest#scheduleAndRejectDoctorRequestTransitionsStatusCleanly`, `AppointmentIntegrationTest` | TC-23 |
| AC-24 | Integration | `ReceptionDeskIntegrationTest#noShowAndDoctorRequestScheduleAndRejectFlow` | TC-24 |

## 2c. Output thật của test runner

```
Database: jdbc:postgresql://localhost:5435/qa_reception_desk (PostgreSQL 16.16)
Successfully validated 22 migrations (Current version of schema "public": 21)
Tests run: 116 (AuthServiceTest: 4, AppointmentIntegrationTest: 5, ReceptionDeskIntegrationTest: 3, DoctorRequestIntegrationTest: 6, ClinicCatalogIntegrationTest: 32, AppointmentServiceTest: 14, ReceptionDeskServiceTest: 10, DoctorRequestServiceTest: 8, ClinicCatalogServiceTest: 20, PatientServiceTest: 3, WorkScheduleServiceTest: 11), Failures: 0, Errors: 0, Skipped: 0
> medischedule-web@0.1.0 typecheck -> tsc --noEmit (exit code 0)
Đã xoá 1 DB: qa_reception_desk
```

## 2d. Chạy thật (`PROJECT/qa-process.md`)

DB backend: `localhost:5435/medischedule` (đã áp `V21__reception_desk.sql`) · Tài khoản: `letan` (`demo@123`)

| AC | Luồng đã đi | Kết quả | Ghi chú |
|---|---|---|---|
| AC-01 | Đăng nhập `letan` → `/admin/bookings` → bấm Sidebar "Lễ tân" (`/admin/reception`) | Đạt | Đủ 3 tab: Tiếp đón hôm nay, Hàng đợi phòng khám, Yêu cầu đặt bác sĩ |
| AC-09 / AC-11 | Mở Modal "Tiếp nhận vãng lai" | Đạt | Hiện đủ buổi khám, lọc khoa, bác sĩ, SĐT, CCCD, BHYT, dị ứng |
| AC-18 / AC-21 | Chuyển sang Tab "Hàng đợi phòng khám" và Tab "Yêu cầu đặt bác sĩ" | Đạt | `GET /api/reception/queue` & `/doctor-requests` 200 OK; không có nút Gọi khám/Hoàn tất; Console sạch |

## 3. Regression Check

- `AppointmentIntegrationTest` (đặt hộ có/không chỉ định bác sĩ, hủy lịch), `DoctorRequestIntegrationTest` (khách/bệnh nhân gửi yêu cầu trang chủ), `ClinicCatalogIntegrationTest` (chuyên khoa/phòng khám), `WorkScheduleServiceTest` đều PASS 100%.

## 4. Open Issues

- Không có.
