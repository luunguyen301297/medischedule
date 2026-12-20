# TEST REPORT: Hoàn thiện đồng bộ dữ liệu, chống xung đột và cấp lại mật khẩu tạm tại quầy cho tài khoản bệnh nhân

- **Verdict:** PASSED
- **Reviewer:** QA Engineer (Solo)

## 1. Test Summary

- **Total:** 8 kịch bản tích hợp/chạy thật + 67 unit tests | **Passed:** 100% | **Failed:** 0
- **Frontend Typecheck:** `npm --prefix D:\medischedule\web run typecheck` → **PASSED** (`exit code 0`)

## 2. Test Cases

| ID | Scenario | Expected | Actual | Status |
|---|---|---|---|---|
| TC-01 | Lễ tân cập nhật SĐT mới (`0999888772`) và họ tên trên hồ sơ đã có TK (`AC-01`, `AC-03`) | `200 OK`; `users.phone` & `users.email` nội bộ đổi sang `0999888772`; SĐT cũ đăng nhập `401`, SĐT mới `200` | `status=200`, `dbRow=0999888772\|0999888772@patient.medischedule.local\|QA Hardening Updated`, `oldPhoneLogin=401`, `newPhoneLoginRole=PATIENT` | ✅ |
| TC-02 | Lễ tân đổi SĐT hồ sơ đã có TK sang SĐT đang thuộc TK khác (`AC-02`) | `409 PHONE_EXISTS`; `patient.phone` & `users.phone` giữ nguyên `0999888771` | `409`, `patientPhoneAfter=0999888771` | ✅ |
| TC-03 | Tạo TK cho hồ sơ có SĐT sai chuẩn 10 số hoặc trống (`AC-04`) | `400 PHONE_INVALID` / `PHONE_REQUIRED` | Unit test `PatientServiceTest` PASS (`PHONE_INVALID`, `PHONE_REQUIRED`) | ✅ |
| TC-04 | Vi phạm unique `uq_users_phone` / tạo TK cho SĐT đã có TK (`AC-05`) | `409 PHONE_EXISTS` (không văng `500`) | Unit test `AuthServiceTest` + Live HTTP `409 PHONE_EXISTS` | ✅ |
| TC-05 | Hồ sơ người thân dùng chung SĐT với tài khoản đã tồn tại (`AC-06`) | `GET /patients/{id}` và `/patients/search` trả `phoneUsedByOtherAccount = true` | `detailFlag=True`, `searchFlag=True` | ✅ |
| TC-06 | Ẩn email kỹ thuật `@patient.medischedule.local` trên API Hồ sơ & Nhắc tái khám (`AC-07`) | `accountEmail = null` với email nội bộ; giữ nguyên với email thật | `accountEmail=NULL` (Live API) + `PatientServiceTest` PASS | ✅ |
| TC-07 | Lễ tân gọi `POST /api/reception/patients/{id}/account/reset-password` (`AC-08`) | `200 OK`, mật khẩu mới 6 ký tự; MK cũ `401`, MK mới đăng nhập `200` | `pwd2Len=6`, `oldPwdLogin=401`, `newPwdLogin=200` | ✅ |
| TC-08 | Bảo vệ quyền & đối tượng khi cấp lại MK (`AC-09`) | Chưa đăng nhập `401`, role `PATIENT` `403`, chưa có TK `400 PATIENT_HAS_NO_ACCOUNT`, không tồn tại `404`, không phải `PATIENT` `409 ACCOUNT_NOT_PATIENT` | `unauth=401`, `patientRole=403`, `unlinked=400`, `notFound=404`, `AuthServiceTest` `409 ACCOUNT_NOT_PATIENT` | ✅ |

## 2b. Ánh xạ AC → tầng test

| AC | Tầng test | File spec | TC liên quan |
|---|---|---|---|
| AC-01 | Unit + Chạy thật (HTTP/DB) | `backend/src/test/java/vn/medischedule/patient/service/PatientServiceTest.java` | TC-01 |
| AC-02 | Unit + Chạy thật (HTTP/DB) | `backend/src/test/java/vn/medischedule/patient/service/PatientServiceTest.java` | TC-02 |
| AC-03 | Unit + Chạy thật (HTTP/DB) | `backend/src/test/java/vn/medischedule/auth/service/AuthServiceTest.java` | TC-01 |
| AC-04 | Unit | `backend/src/test/java/vn/medischedule/patient/service/PatientServiceTest.java` | TC-03 |
| AC-05 | Unit + Chạy thật (HTTP) | `backend/src/test/java/vn/medischedule/auth/service/AuthServiceTest.java` | TC-04 |
| AC-06 | Unit + Chạy thật (HTTP/UI) | `backend/src/test/java/vn/medischedule/patient/service/PatientServiceTest.java` | TC-05 |
| AC-07 | Unit + Chạy thật (HTTP/UI) | `backend/src/test/java/vn/medischedule/patient/service/PatientServiceTest.java` | TC-06 |
| AC-08 | Unit + Chạy thật (HTTP/DB) | `backend/src/test/java/vn/medischedule/patient/service/PatientServiceTest.java` | TC-07 |
| AC-09 | Unit + Chạy thật (HTTP) | `backend/src/test/java/vn/medischedule/auth/service/AuthServiceTest.java`, `PatientServiceTest.java` | TC-08 |

## 2c. Output thật của test runner

```text
[INFO] Running vn.medischedule.auth.service.AuthServiceTest
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 3.236 s -- in vn.medischedule.auth.service.AuthServiceTest
[INFO] Running vn.medischedule.booking.service.ReceptionDeskServiceTest
[INFO] Tests run: 20, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.855 s -- in vn.medischedule.booking.service.ReceptionDeskServiceTest
[INFO] Running vn.medischedule.emr.service.FollowUpReminderServiceTest
[INFO] Tests run: 16, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.217 s -- in vn.medischedule.emr.service.FollowUpReminderServiceTest
[INFO] Running vn.medischedule.patient.service.PatientServiceTest
[INFO] Tests run: 24, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.272 s -- in vn.medischedule.patient.service.PatientServiceTest
[INFO]
[INFO] Results:
[INFO]
[INFO] Tests run: 67, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

## 2d. Chạy thật

DB backend: `localhost:5435/medischedule` (dev local Docker, không phải prod) · Dữ liệu test đã được dọn sạch (`CLEANUP_REMAINING=0`).

| AC | Luồng đã đi | Kết quả | Ghi chú |
|---|---|---|---|
| AC-01, AC-03 | `PUT /api/reception/patients/{id}` đổi tên + SĐT mới → kiểm bảng `users` + login SĐT cũ/mới | Đạt | SĐT cũ `401`, SĐT mới `200`, email nội bộ tự xoay theo SĐT mới |
| AC-02 | `PUT /api/reception/patients/{id}` đổi sang SĐT của tài khoản khác | Đạt | `409 PHONE_EXISTS`, rollback giữ nguyên SĐT cũ |
| AC-05, AC-06 | Tạo hồ sơ người thân cùng SĐT → `GET /patients/{id}` & `/patients/search` → gọi tạo TK | Đạt | `phoneUsedByOtherAccount = true`, gọi tạo TK trả `409 PHONE_EXISTS` |
| AC-07 | `GET /api/reception/patients/{id}` với TK dùng email nội bộ | Đạt | `accountEmail = null` |
| AC-08, AC-09 | `POST /api/reception/patients/{id}/account/reset-password` (401, 403, 400, 404, 200 + login MK cũ/mới) | Đạt | MK cũ `401`, MK mới 6 ký tự đăng nhập `200` |

## 3. Regression Check

- `ReceptionDeskServiceTest` (20/20 PASS): check-in, tiếp nhận vãng lai, đổi bác sĩ, đẩy khung giờ 10 phút không bị ảnh hưởng.
- `FollowUpReminderServiceTest` (16/16 PASS): truy vấn danh sách nhắc tái khám và gửi nhắc trong ứng dụng hoạt động bình thường.

## 4. Open Issues

- Không có.
