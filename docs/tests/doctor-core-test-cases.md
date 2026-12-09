# TEST REPORT: Khu Bác sĩ — Lô 1 (Hàng đợi phòng khám, Khám bệnh, Kê đơn điện tử & Tra cứu EMR)

- **Verdict:** PASSED
- **Reviewer:** QA Engineer
- **Kịch bản:** Kịch bản tự duyệt theo checklist §3.4 (2026-12-09)

## 1. Test Summary

- **Total:** 27 test cases (bao phủ đủ AC-01..AC-27 + 67 test hồi quy) | **Passed:** 27/27 (87/87 automated tests + 3/3 live UI flows) | **Failed:** 0

## 2. Test Cases

| ID | Scenario | Expected | Actual | Status |
|---|---|---|---|---|
| TC-01 | Đăng nhập tài khoản `DOCTOR` (`bacsi` / `demo@123`), mở `/` | Tự điều hướng sang `/doctor/queue`, hiển thị menu Hàng đợi & Khám bệnh, Duyệt thay thế thuốc, Tra cứu EMR (thu gọn/mở rộng mượt không đè chữ) | Chuyển hướng `/doctor/queue`, `GET /api/doctor/queue` HTTP 200, hiển thị đủ 3 mục menu + thống kê ca + nút Gọi số tiếp theo | ✅ |
| TC-02 | Gọi `/api/doctor/**` không token / sai role (`PATIENT`, `RECEPTIONIST`, `PHARMACIST`) / bác sĩ bị tắt hồ sơ `staff` | 401 khi không token, 403 khi sai vai trò hoặc `DOCTOR_PROFILE_REQUIRED` | Đúng 401/403 và mã lỗi `DOCTOR_PROFILE_REQUIRED` trong `DoctorCoreIntegrationTest` | ✅ |
| TC-03 | Đăng nhập `ADMIN` (`admin` / `admin@123`), mở `/admin/doctor` | Chuyển hướng sang `/doctor/queue`, hiển thị màn hướng dẫn mở Tra cứu EMR / Duyệt thay thế / Màn hình gọi số (không hiện trang giữ chỗ) | Redirect sang `/doctor/queue`, hiện màn hướng dẫn Admin với 3 nút điều hướng nhanh + nút Về khu Quản trị, không còn Coming Soon | ✅ |
| TC-04 | Xem bảng hàng đợi bác sĩ trong ngày có ca `IN_PROGRESS`, `CHECKED_IN`, `DONE`, `NO_SHOW` (kể cả ca `IN_PROGRESS` tồn đọng ngày cũ) | Sắp thứ tự `IN_PROGRESS` → `CHECKED_IN` tăng theo STT → `DONE` → `NO_SHOW`, kèm cảnh báo dị ứng, kênh, triệu chứng, số lần gọi | Trả đúng thứ tự ưu tiên và metadata dị ứng/triệu chứng/callCount (`DoctorCoreIntegrationTest`) | ✅ |
| TC-05 | Bác sĩ chưa có ca `IN_PROGRESS` bấm `POST /api/doctor/queue/call-next` (hoặc gọi 1 ca cụ thể) | Chuyển sang `IN_PROGRESS`, ghi `startedAt`, `callCount >= 1`, `lastCalledAt` | Chuyển `IN_PROGRESS`, `callCount = 1`, `startedAt` & `lastCalledAt` khác null (`DoctorCoreIntegrationTest`, `DoctorQueueServiceTest`) | ✅ |
| TC-06 | Bác sĩ đang có 1 ca `IN_PROGRESS`, gọi tiếp ca khác | Trả `409 DOCTOR_BUSY`, giữ nguyên trạng thái ca chờ | Trả `409 DOCTOR_BUSY`, ca chờ vẫn `CHECKED_IN` (`DoctorCoreIntegrationTest`, `DoctorQueueServiceTest`) | ✅ |
| TC-07 | Bác sĩ gọi nhắc loa 3 lần (`1 → 2 → 3`) rồi đánh dấu vắng mặt | Tăng `callCount` lên 3, cho phép chuyển sang `NO_SHOW` | Nhắc loa tăng `callCount` lên 3, `no-show` trả 200 chuyển `NO_SHOW` (`DoctorCoreIntegrationTest`, `DoctorQueueServiceTest`) | ✅ |
| TC-08 | Bác sĩ đánh dấu vắng mặt khi `callCount < 3` trong ngày | Trả `409 CALL_COUNT_INSUFFICIENT`, không đổi trạng thái | Trả `409 CALL_COUNT_INSUFFICIENT` khi `callCount = 1, 2` (`DoctorCoreIntegrationTest`, `DoctorQueueServiceTest`) | ✅ |
| TC-09 | Bác sĩ chuyển bệnh nhân sang bác sĩ khác đang trực cùng buổi hôm nay | Đưa về `CHECKED_IN` cuối hàng đợi bác sĩ đích, reset `callCount = 0`, `designated = false`, ghi `AuditLog` `APPOINTMENT_TRANSFER` | Chuyển bác sĩ thành công, cấp STT mới ở hàng chờ bác sĩ đích, reset `callCount = 0`, ghi `audit_log` `APPOINTMENT_TRANSFER` (`DoctorCoreIntegrationTest`, `DoctorQueueServiceTest`) | ✅ |
| TC-10 | Chuyển phòng khi ca đã `DONE`/`NO_SHOW`, trùng bác sĩ hiện tại hoặc đã ký đơn thuốc/bệnh án | Trả 400/409 kèm thông báo tiếng Việt, không chuyển | Trả 400/409 đúng mã lỗi tiếng Việt, dữ liệu không đổi (`DoctorCoreIntegrationTest`, `DoctorQueueServiceTest`) | ✅ |
| TC-11 | Gọi `GET /api/public/queue-display` và stream SSE `/api/public/queue-display/stream` (và mở `/queue-display`) | Trả `latestCalled`, `calling`, `waiting` công khai không cần đăng nhập; giới hạn kết nối SSE theo IP và giải phóng khi đóng | HTTP 200 công khai trên cả MockMvc và trình duyệt `/queue-display`; giới hạn & thu hồi slot IP chuẩn trong `QueueEventHubTest` | ✅ |
| TC-12 | Bác sĩ phụ trách lưu nháp bệnh án (triệu chứng, tiền sử, sinh hiệu, ICD-10, chẩn đoán, lời dặn, tái khám) | Lưu thành công, `signedAt == null`, trạng thái vẫn `IN_PROGRESS` | HTTP 200, lưu đủ trường lâm sàng & sinh hiệu JSONB, `signedAt == null` (`DoctorCoreIntegrationTest`) | ✅ |
| TC-13 | Nhập sinh hiệu sai ngưỡng / `"NaN"` / chữ hoặc `followUpDate <= visitDate` | Trả `400 INVALID_CLINICAL_DATA` kèm `fields` chi tiết từng trường sai, không lưu | Trả `400 INVALID_CLINICAL_DATA` với map `fields` chi tiết (`DoctorCoreIntegrationTest`, `DoctorEmrServiceTest`) | ✅ |
| TC-14 | Chỉ định dịch vụ `LAB`, nhập kết luận + chỉ số + tải tệp PDF kết quả lên MinIO riêng tư | Tạo `ORDERED`, sau khi nhập/tải tệp chuyển `DONE`; bác sĩ phụ trách tải được tệp, bác sĩ khác bị chặn `403` khi ca chưa ký | Tạo `ORDERED`, cập nhật kết quả + upload PDF chuyển `DONE`, bác sĩ khác bị `403` trước khi ký và tải được `200` sau khi ký (`DoctorCoreIntegrationTest`) | ✅ |
| TC-15 | Hủy chỉ định CLS khi `ORDERED` vs khi đã `DONE` / bệnh án đã ký | `ORDERED` chuyển `CANCELLED`; đã `DONE` hoặc đã ký trả `409` | `ORDERED` hủy `200 CANCELLED`; sau khi `DONE` hoặc bệnh án đã ký trả `409` (`DoctorCoreIntegrationTest`) | ✅ |
| TC-16 | Lập kế hoạch theo dõi bệnh mạn tính (`CarePlan`) trong phiên khám `IN_PROGRESS` (và chặn khi không `IN_PROGRESS`) | Tạo `CarePlan` `ACTIVE` với ICD-10, ngưỡng, giờ nhắc; không đang khám trả `409 VISIT_NOT_IN_PROGRESS` | Tạo `CarePlan` `201 ACTIVE`; ngoài `IN_PROGRESS` trả `409 VISIT_NOT_IN_PROGRESS` (`DoctorCoreIntegrationTest`, `DoctorEmrServiceTest`) | ✅ |
| TC-17 | Ký & hoàn tất bệnh án khi đủ ICD-10 + chẩn đoán (và chặn nếu còn đơn thuốc `DRAFT` có dòng thuốc) | Còn đơn nháp có thuốc trả `409 PRESCRIPTION_NOT_SIGNED`; sau khi ký hoặc xóa đơn nháp thì ký bệnh án (`signedAt`), chuyển lượt khám sang `DONE` (`finishedAt`) và khóa sửa | Chặn `409` khi còn đơn nháp có thuốc; sau khi ký đơn thì ký bệnh án `200`, chuyển `DONE`, sửa lại bệnh án/CLS trả `409` (`DoctorCoreIntegrationTest`, `DoctorEmrServiceTest`) | ✅ |
| TC-18 | Bấm ký hoàn tất bệnh án khi thiếu mã ICD-10 hoặc thiếu chẩn đoán | Trả `400 RECORD_INCOMPLETE` kèm `fields`, giữ nguyên `IN_PROGRESS` | Trả `400 RECORD_INCOMPLETE` kèm `fields` (`DoctorCoreIntegrationTest`, `DoctorEmrServiceTest`) | ✅ |
| TC-19 | Kê thuốc trùng ghi chú dị ứng (không phân biệt dấu) hoặc trùng hoạt chất trong đơn | Cảnh báo `ALLERGY` / `DUPLICATE_INGREDIENT`; chặn ký đơn `409 ALLERGY_OR_INTERACTION_WARNING` nếu không có `overrideReason` | Trả danh sách `warnings` (`ALLERGY`, `DUPLICATE_INGREDIENT`) và chặn ký `409` khi thiếu `overrideReason` (`DoctorCoreIntegrationTest`, `DoctorPrescriptionServiceTest`) | ✅ |
| TC-20 | Sao chép đơn thuốc cũ đã ký từ lượt khám trước của cùng bệnh nhân | Nạp các thuốc còn kinh doanh vào đơn nháp hiện tại và tự chạy lại kiểm tra dị ứng/trùng hoạt chất | `prescriptions/history` trả đơn cũ, `prescription/copy/{rxId}` trả `200` với các dòng thuốc đã nạp lại (`DoctorCoreIntegrationTest`) | ✅ |
| TC-21 | Ký số đơn thuốc hợp lệ (hoặc có `overrideReason`) | Sinh mã `nationalRxCode` duy nhất, chuyển `SIGNED`, ghi `signedAt` | Chuyển `SIGNED`, sinh mã `nationalRxCode` khác rỗng, lưu `overrideReason` & `signedAt` (`DoctorCoreIntegrationTest`, `DoctorPrescriptionServiceTest`) | ✅ |
| TC-22 | Ký đơn rỗng hoặc sửa/xóa dòng thuốc trên đơn đã `SIGNED`/`DISPENSED` | Chặn 400/409 (`EMPTY_PRESCRIPTION` / `PRESCRIPTION_LOCKED`) | Ký đơn rỗng trả `400`, sửa đơn đã ký trả `409` (`DoctorCoreIntegrationTest`) | ✅ |
| TC-23 | Dược sĩ đề xuất thuốc thay thế (`PENDING`), bác sĩ từ chối (bắt buộc lý do) hoặc duyệt (`APPROVED`) | Từ chối thiếu lý do trả `400 NOTE_REQUIRED`; duyệt hợp lệ chuyển `APPROVED`, lưu người và thời điểm duyệt | Từ chối rỗng trả `400`; duyệt hợp lệ trả `200 APPROVED` (`DoctorCoreIntegrationTest`, `DoctorPrescriptionServiceTest`) | ✅ |
| TC-24 | Duyệt/từ chối lại dòng thay thế không còn `PENDING` hoặc đơn đã `DISPENSED` | Trả `409` (`SUBSTITUTE_NOT_PENDING` / `PRESCRIPTION_ALREADY_DISPENSED`) | Duyệt lại lần 2 trả `409` (`DoctorCoreIntegrationTest`) | ✅ |
| TC-25 | Bác sĩ tìm bệnh nhân theo Mã BN / CCCD / SĐT và mở hồ sơ EMR + xem chi tiết bệnh án / file CLS đã ký | Trả đúng hồ sơ + lượt khám đã ký; tự động ghi `AuditLog` `RECORD_VIEW` cho cả hồ sơ bệnh nhân, bệnh án và file CLS | HTTP 200 trên cả tích hợp và trình duyệt (`/doctor/emr/10`); xác nhận đủ 3 bản ghi `RECORD_VIEW` (`patient`, `medical_record`, `lab_order`) trong `audit_log` | ✅ |
| TC-26 | Tra cứu từ khóa không khớp hoặc bệnh nhân chưa có lượt khám đã ký | Không khớp trả danh sách rỗng `[]`; chưa có ca đã ký vẫn trả thông tin hành chính/dị ứng kèm `visits: []` | Từ khóa lạ trả `[]`, hồ sơ chưa có ca ký trả `visits: []` (`DoctorCoreIntegrationTest`) | ✅ |
| TC-27 | Xuất bệnh án trích sao (`POST /api/doctor/emr/records/{id}/export`) | Trả dữ liệu bệnh án đã ký chuẩn in và ghi `AuditLog` `RECORD_EXPORT` | HTTP 200 mở bản in trích sao trên trình duyệt và xác nhận bản ghi `RECORD_EXPORT` trong `audit_log` (`DoctorCoreIntegrationTest`) | ✅ |

### Cổng kịch bản 5 mục (`PROJECT/qa-process.md`)

1. **Mọi AC có dòng ánh xạ:** Đạt — đủ 27/27 AC (`AC-01`..`AC-27`) ở mục 2b.
2. **AC có logic backend/race/migration/phân quyền có test tự động:** Đạt — `AC-02`, `AC-04`..`AC-27` đều có Integration/Unit test tự động; `AC-01` và `AC-03` được kiểm trực tiếp trên trình duyệt thật.
3. **AC Thủ công có steps + expected rõ ràng:** Đạt — ghi tại TC-01, TC-03 và mục 2d.
4. **Không còn AC mơ hồ:** Đạt — 0 câu hỏi mở.
5. **Endpoint mới có integration test qua HTTP client theo đúng luồng thật:** Đạt — `DoctorCoreIntegrationTest` gọi `MockMvc` từ bước lễ tân tạo lượt khám vãng lai (`/api/reception/walk-in`) → bác sĩ gọi khám → lưu/ký bệnh án & CLS & đơn thuốc → dược sĩ đề xuất thay thế (`/api/pharmacy/prescriptions/{rxId}/items/{itemId}/substitutions`) → bác sĩ duyệt → tra cứu/xuất EMR.

## 2b. Ánh xạ AC → tầng test

| AC | Tầng test | File spec | TC liên quan |
|---|---|---|---|
| AC-01 | Thủ công (Chạy thật) | Trình duyệt `http://localhost:5175` (`bacsi` → `/doctor/queue`) | TC-01 |
| AC-02 | Integration | `backend/src/test/java/vn/medischedule/emr/DoctorCoreIntegrationTest.java` | TC-02 |
| AC-03 | Thủ công (Chạy thật) | Trình duyệt `http://localhost:5175` (`admin` → `/admin/doctor` → `/doctor/queue`) | TC-03 |
| AC-04 | Integration | `backend/src/test/java/vn/medischedule/emr/DoctorCoreIntegrationTest.java` | TC-04 |
| AC-05 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorQueueServiceTest.java` | TC-05 |
| AC-06 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorQueueServiceTest.java` | TC-06 |
| AC-07 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorQueueServiceTest.java` | TC-07 |
| AC-08 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorQueueServiceTest.java` | TC-08 |
| AC-09 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorQueueServiceTest.java` | TC-09 |
| AC-10 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorQueueServiceTest.java` | TC-10 |
| AC-11 | Integration + Unit + Thủ công | `DoctorCoreIntegrationTest.java`, `QueueEventHubTest.java`, `/queue-display` | TC-11 |
| AC-12 | Integration | `backend/src/test/java/vn/medischedule/emr/DoctorCoreIntegrationTest.java` | TC-12 |
| AC-13 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorEmrServiceTest.java` | TC-13 |
| AC-14 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorEmrServiceTest.java` | TC-14 |
| AC-15 | Integration | `backend/src/test/java/vn/medischedule/emr/DoctorCoreIntegrationTest.java` | TC-15 |
| AC-16 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorEmrServiceTest.java` | TC-16 |
| AC-17 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorEmrServiceTest.java` | TC-17 |
| AC-18 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorEmrServiceTest.java` | TC-18 |
| AC-19 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorPrescriptionServiceTest.java` | TC-19 |
| AC-20 | Integration | `backend/src/test/java/vn/medischedule/emr/DoctorCoreIntegrationTest.java` | TC-20 |
| AC-21 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorPrescriptionServiceTest.java` | TC-21 |
| AC-22 | Integration | `backend/src/test/java/vn/medischedule/emr/DoctorCoreIntegrationTest.java` | TC-22 |
| AC-23 | Integration + Unit | `DoctorCoreIntegrationTest.java`, `DoctorPrescriptionServiceTest.java` | TC-23 |
| AC-24 | Integration | `backend/src/test/java/vn/medischedule/emr/DoctorCoreIntegrationTest.java` | TC-24 |
| AC-25 | Integration + Unit + Thủ công | `DoctorCoreIntegrationTest.java`, `DoctorEmrServiceTest.java`, `/doctor/emr` | TC-25 |
| AC-26 | Integration | `backend/src/test/java/vn/medischedule/emr/DoctorCoreIntegrationTest.java` | TC-26 |
| AC-27 | Integration + Unit + Thủ công | `DoctorCoreIntegrationTest.java`, `DoctorEmrServiceTest.java`, `/doctor/emr` | TC-27 |

## 2c. Output thật của test runner

### Backend Maven Surefire (trên DB `jdbc:postgresql://localhost:5435/qa_doctor_core`)

```text
[INFO] Running vn.medischedule.aftercare.VisitReviewIntegrationTest
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 13.79 s -- in vn.medischedule.aftercare.VisitReviewIntegrationTest
[INFO] Running vn.medischedule.booking.ReceptionDeskIntegrationTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.204 s -- in vn.medischedule.booking.ReceptionDeskIntegrationTest
[INFO] Running vn.medischedule.booking.service.DoctorQueueServiceTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.136 s -- in vn.medischedule.booking.service.DoctorQueueServiceTest
[INFO] Running vn.medischedule.booking.service.QueueEventHubTest
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.015 s -- in vn.medischedule.booking.service.QueueEventHubTest
[INFO] Running vn.medischedule.clinic.ClinicCatalogIntegrationTest
[INFO] Tests run: 32, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 17.80 s -- in vn.medischedule.clinic.ClinicCatalogIntegrationTest
[INFO] Running vn.medischedule.emr.DoctorCoreIntegrationTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 17.78 s -- in vn.medischedule.emr.DoctorCoreIntegrationTest
[INFO] Running vn.medischedule.emr.service.DoctorEmrServiceTest
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.776 s -- in vn.medischedule.emr.service.DoctorEmrServiceTest
[INFO] Running vn.medischedule.patient.PatientAreaIntegrationTest
[INFO] Tests run: 19, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 6.118 s -- in vn.medischedule.patient.PatientAreaIntegrationTest
[INFO] Running vn.medischedule.pharmacy.service.DoctorPrescriptionServiceTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.411 s -- in vn.medischedule.pharmacy.service.DoctorPrescriptionServiceTest
[INFO]
[INFO] Results:
[INFO]
[INFO] Tests run: 87, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
[INFO] Total time:  01:03 min
[INFO] Finished at: 2026-12-09T01:28:07+07:00
```

### Frontend TypeScript Typecheck (`web/`)

```text
> medischedule-web@0.1.0 typecheck
> tsc --noEmit
(exit code 0)
```

## 2d. Chạy thật

Kiểm thử trực tiếp trên hệ thống đang chạy (`Backend :8085` với Flyway `V40__doctor_core.sql` + `R__seed_dev_data.sql` trên `jdbc:postgresql://localhost:5435/medischedule`, `Web :5175`):

1. **Màn hình gọi số công khai (`http://localhost:5175/queue-display` — chưa đăng nhập):**
   - Tải thành công không bị redirect về `/login`; `GET /api/public/queue-display`, `GET /api/public/specialties`, `GET /api/public/queue-display/stream` (SSE) đều trả `HTTP 200`, hiển thị `MediSchedule — Bảng Gọi Số Phòng Khám` và trạng thái `Cập nhật trực tiếp`.
2. **Luồng Bác sĩ (`bacsi` / `demo@123` — `AC-01`, `D3`, `D2`, `D5`):**
   - Phát hiện trong lượt chạy đầu: tài khoản demo `bacsi` ở `R__seed_dev_data.sql` chưa được seed dòng `staff` mặc định (gây `403 DOCTOR_PROFILE_REQUIRED` trên DB dev mới) và sidebar `DoctorLayout` trên màn hình hẹp `<= 900px` chưa tự bật `collapsed`. Đã bổ sung seed `staff` idempotent vào `R__seed_dev_data.sql` (đồng bộ `scripts/export_seed.py`) và sửa CSS/state `collapsed` của `DoctorLayout`.
   - Kiểm thử lại sau khi sửa: đăng nhập `bacsi` tự chuyển hướng về `/doctor/queue`, `GET /api/doctor/queue` trả `HTTP 200` (`BS. Trần Minh Khoa · Chuyên khoa Nội tổng quát`, 4 thẻ thống kê, nút `Gọi số tiếp theo`); sidebar thu gọn & mở rộng mượt với đủ 3 mục (`Hàng đợi & Khám bệnh`, `Duyệt thay thế thuốc`, `Tra cứu EMR`); mở `/doctor/substitutions` trả `HTTP 200`; mở `/doctor/emr` tìm `"09"` trả `HTTP 200`, mở hồ sơ `BN000010` (`/doctor/emr/10`), bấm `Xem bệnh án` (`MOCKFU07`) và `Xuất trích sao` đều trả `HTTP 200` và mở modal chuẩn in sạch đẹp, 0 console error / 0 lỗi 5xx.
3. **Luồng Quản trị (`admin` / `admin@123` — `AC-03`):**
   - Mở `http://localhost:5175/admin/doctor` tự chuyển hướng sang `/doctor/queue` với màn hình hướng dẫn dành cho tài khoản Quản trị (3 nút mở `Tra cứu EMR`, `Duyệt thay thế thuốc`, `Màn hình gọi số` + nút `Về khu Quản trị`), không còn trang giữ chỗ; mở `/doctor/substitutions` từ `admin` thấy đầy đủ đề xuất thay thế thuốc mẫu `MAU24RX0002` (`Acetylcystein 200mg` → `Mucosolvan 30mg`).

## 3. Regression Check

- `ClinicCatalogIntegrationTest` (32 tests): **PASS** — xác nhận seed `staff` mới không ảnh hưởng tới quản lý chuyên khoa, phòng khám và nhân sự.
- `ReceptionDeskIntegrationTest` (5 tests): **PASS** — lễ tân tiếp đón, check-in, tạo ca vãng lai hoạt động nguyên vẹn.
- `PatientAreaIntegrationTest` (19 tests) & `VisitReviewIntegrationTest` (11 tests): **PASS** — bệnh nhân xem lịch sử khám, đơn thuốc, kết quả CLS và đánh giá sau khám không bị hồi quy bởi migration `V40__doctor_core.sql`.
