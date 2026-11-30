# TEST REPORT: Đánh giá lượt khám và bỏ cụm lọc Lịch sử khám (`visit-review`)

- **Verdict (đề xuất):** PASSED — test tự động xanh 52/52, 16/16 AC có test, chạy thật 22/23 TC đạt, không lỗi mở.
  TC-20 chưa chạy thật được vì trên DB dev không còn lượt nào trong hạn để gửi (phần server đã phủ bằng test tự động).
  Có 1 nit giao diện, xem mục 4.
- **Kịch bản:** phiên task duyệt 30/11/2026 (mục 1). **Diff đã test:** `origin/main..80d4dcf` (nhánh
  `claude/visit-review-b0faa4`) + test QA.
- **Chỉnh theo phiên task:** TC-42 — Jackson mặc định ép `4.5` → 4 nên chỉ khẳng định "không 500"; `"abc"` vẫn 400.
- **Nguồn:** BA spec `docs/tasks/visit-review-ba-spec.md` (AC-01…AC-15 + AC-07b = 16 AC, GĐ-01…06) · design
  `docs/design/visit-review-tech-design.md` · TL review `docs/reviews/design-review-visit-review.md`.
- **Reviewer:** QA Engineer (session QA của task)

## 0. Phạm vi & chiến lược

| Vùng | Lý do vào phạm vi |
|---|---|
| `aftercare`: `VisitReviewController`, `VisitReviewService`, `FeedbackRepository`, entity `Feedback`, DTO | Mới |
| `emr`: `EmrService.reviewableVisit` (+ `ReviewableVisit`) | Mới, dùng lại `requireRecord` |
| `booking`: `AppointmentService.doctorStaffId` | Mới (chỉ đọc) |
| Migration `V31__feedback_visit_review.sql` | Schema: `nps` bỏ NOT NULL, 3 cột, CHECK độ dài, 2 index |
| Web `features/patient`: `HistoryPage` (bỏ lọc, ghép đánh giá), `ReviewDialog` mới, `api.ts`, `patient.css` | Chỉ quan sát được qua UI → Thủ công + Chạy thật |
| **Hồi quy** (spec §4): trang Lịch sử khám — danh sách, nhóm theo năm (mới nhất trước), tóm tắt hồ sơ, link "Xem hồ sơ"; API `GET /api/patient/records` không đổi | `HistoryPage` bị viết lại một phần; `EmrService` thêm method cạnh `history`/`requireRecord` |

Ngoài phạm vi: trang chi tiết `/me/records/:id` (GĐ-02, chỉ kiểm link vẫn mở được), mobile, màn thống kê Admin, các trang
khác của khu bệnh nhân (Lịch hẹn của tôi) — không bị diff chạm theo design.

**Tầng test**

| Tầng | Dùng cho | Ghi chú |
|---|---|---|
| Unit (Mockito, `Clock` cố định `Asia/Ho_Chi_Minh`) | Biên 30 ngày (ngày 30 OK / 31 từ chối), trim nhận xét, thứ tự kiểm (404 trước hạn/trùng), đua → 409, `reviewableVisit` từ chối lượt chưa `DONE` / chưa ký / không sở hữu | Không nạp app — `VisitReviewServiceTest`, `EmrServiceTest` |
| Integration (`@SpringBootTest` + `MockMvc`, không `@Transactional` lớp, DB `qa_visit_review`) | 2 endpoint qua HTTP, 401/403/404, 400 `fields`, 409 tuần tự + đồng thời, 422, dữ liệu lưu (AC-15), migration V31, hồi quy `GET /api/patient/records` | Đăng nhập thật qua `/api/auth/login` |
| Thủ công (Chạy thật `:5175` + backend dev) | Bỏ cụm lọc, nút "Đánh giá", hộp đánh giá, lỗi tại chỗ, thông báo, khối chỉ đọc, giữ giá trị khi lỗi, hồi quy hiển thị | Web chưa có runner test → logic hiển thị (`canReview`, ghép theo `appointmentId`) chỉ kiểm thủ công; `npm run typecheck` bắt buộc |

**Luồng dữ liệu cho integration (cổng mục 5):**

- Chưa có API bác sĩ ký bệnh án → dùng **dữ liệu mẫu V24**: tài khoản `benhnhan.mau@example.com` (đăng nhập qua HTTP,
  `setUp` đặt mật khẩu như `PatientAreaIntegrationTest`), lượt `MAU24AAC` (DONE + đã ký), `MAU24AAB` (DONE + đã ký, cũ),
  `MAU24AAD` (DONE, bệnh án chưa ký). Luồng: đăng nhập → `GET /api/patient/records` lấy `appointmentId` từ danh sách →
  `POST /api/patient/visit-reviews` với id đó → `GET /api/patient/visit-reviews`. Không seed lượt khám mới ngay trước lệnh gọi.
- Ngoại lệ có ghi rõ trong test (không có API tương ứng): `UPDATE appointment SET visit_date = …` để đặt ngày khám đúng
  biên (V24 tính ngày theo `CURRENT_DATE` lúc migration chạy, DB `qa_*` dùng lại qua nhiều ngày sẽ trôi mốc); đổi
  `status` để có lượt "đã ký nhưng chưa DONE". `@BeforeEach`/`@AfterEach` xoá `feedback` của các lượt mẫu và trả
  `visit_date`/`status` về gốc.
- Tài khoản khác: `benhnhan` (seed dev, `demo@123`) — có hồ sơ nhưng không sở hữu lượt `MAU24*`.

## 1. Kịch bản

### A. Bỏ cụm lọc + hồi quy trang Lịch sử khám

| TC | AC | Tầng | Điều kiện | Bước | Kết quả mong đợi |
|---|---|---|---|---|---|
| TC-01 | AC-01 | Thủ công | Tài khoản mẫu V24 (3 lượt đã ký) | Mở `/me/history` | Không còn ô "Chuyên khoa", "Năm" (không có `form` "Lọc lịch sử khám"); hiện đủ 3 lượt `AAC`, `AAB`, `AAA` |
| TC-02 | AC-01 | Thủ công | Như TC-01 | Nhìn tiêu đề năm | Lượt nhóm dưới tiêu đề năm, năm mới nhất trước; trong năm mới nhất trước (thứ tự như API trả) |
| TC-03 | AC-01 (hồi quy) | I | Tài khoản mẫu | `GET /api/patient/records` | Không đổi so với `patient-history`: `visits` = 3, thứ tự AAC → AAB → AAA, `visitCount`, `lastVisitDate`, `profile` đủ trường (dùng lại `PatientAreaIntegrationTest#qaSampleHistoryCountsProfilesAndOwnership`) |
| TC-04 | AC-02 | Thủ công | Tài khoản có hồ sơ, 0 lượt (vd tài khoản bệnh nhân mới tạo, như ảnh BN000007) | Mở `/me/history` | "Chưa có lần khám nào" + nút "Đặt lịch khám" (bấm → `/#dat-lich`); không có cụm lọc; không có chữ "Không có lượt khám khớp bộ lọc" |
| TC-05 | AC-02 (hồi quy) | Thủ công | Tài khoản chưa có hồ sơ | Mở `/me/history` | "Tài khoản chưa có hồ sơ khám nào" + nút như cũ |
| TC-06 | hồi quy | Thủ công | Như TC-01 | Nhìn khung tóm tắt bên phải | Họ tên, mã BN, ngày sinh · giới tính, BHYT (hưởng %, hạn), dị ứng, "3 lượt · gần nhất dd/mm/yyyy" — như trước |
| TC-07 | hồi quy | Thủ công | Như TC-01 | Bấm "Xem hồ sơ" ở từng lượt | Mở `/me/records/<appointmentId>` đúng lượt; nút "Xem hồ sơ" vẫn có ở cả lượt đã/chưa/không được đánh giá |
| TC-08 | hồi quy | Thủ công | Như TC-01 | Nhìn từng lượt | Dòng ngày · buổi · bác sĩ · chuyên khoa, chẩn đoán + ICD, pill chỉ định / đơn thuốc / tái khám như trước |
| TC-09 | hồi quy | Thủ công | Như TC-01 | Mở trang ở 360px | Không cuộn ngang; khối đánh giá / nút "Đánh giá" xuống dòng gọn |
| TC-10 | hồi quy | Lệnh | — | `npm run typecheck` trong `web/` | exit 0; `grep pt-filters web/src` không còn chỗ dùng (hoặc CSS còn nhưng vẫn có nơi dùng) |

### B. Gửi đánh giá — giao diện

| TC | AC | Tầng | Điều kiện | Bước | Kết quả mong đợi |
|---|---|---|---|---|---|
| TC-11 | AC-03 | Thủ công | Lượt `AAC` (ngày khám = hôm nay − 30, chưa đánh giá) | Mở `/me/history` | Lượt `AAC` có nút "Đánh giá" |
| TC-12 | AC-09 | Thủ công | Lượt `AAB` (−120 ngày), `AAA` (−300), chưa đánh giá | Mở `/me/history` | Không có nút "Đánh giá", không dòng nhắc nào về đánh giá; lượt vẫn hiện đủ thông tin + "Xem hồ sơ" |
| TC-13 | AC-04 | Thủ công | Như TC-11 | Bấm "Đánh giá" | Hộp mở: ngày khám, tên bác sĩ, chuyên khoa; "Dịch vụ phòng khám" (5 sao), "Bác sĩ <tên>" (5 sao), "Nhận xét" (không bắt buộc, bộ đếm `0 / 1000`, không gõ được ký tự thứ 1001); dòng "Đánh giá gửi rồi sẽ không sửa được"; nút "Gửi đánh giá" |
| TC-14 | AC-06 | Thủ công | Hộp mở, chưa chọn sao | Bấm "Gửi đánh giá" | Không gửi (không có request POST); "Vui lòng chọn số sao" dưới cả hai phần |
| TC-15 | AC-06 | Thủ công | Chọn sao dịch vụ, bỏ trống bác sĩ | Bấm "Gửi đánh giá" | Chỉ phần "Bác sĩ" báo lỗi; không gửi |
| TC-16 | AC-05, AC-08 | Thủ công | Chọn 4 sao dịch vụ, 5 sao bác sĩ, nhận xét "  Bác sĩ tận tâm  " | Bấm "Gửi đánh giá" | Hộp đóng; thông báo "Cảm ơn bạn đã đánh giá"; lượt `AAC` không còn nút "Đánh giá", hiện "Dịch vụ" 4 sao, "Bác sĩ" 5 sao (chỉ đọc, bấm không đổi), nhận xét "Bác sĩ tận tâm"; không có nút sửa/xoá |
| TC-17 | AC-08 | Thủ công | Sau TC-16 | Tải lại trang | Vẫn hiện đánh giá đã gửi (lấy từ server) |
| TC-18 | AC-07b | Thủ công | Mở hộp đánh giá ở tab 1 với lượt chưa đánh giá; ở tab 2 gửi đánh giá cùng lượt | Ở tab 1 chọn sao + nhận xét, bấm "Gửi đánh giá" | Hộp vẫn mở, giữ nguyên sao và nhận xét; thông báo lỗi "Lượt khám này đã được đánh giá"; danh sách phía sau tải lại → lượt hiện đánh giá từ tab 2 |
| TC-19 | AC-07b | Thủ công | Hộp mở, chặn mạng (DevTools offline hoặc dừng backend) | Bấm "Gửi đánh giá" | Hộp vẫn mở, giữ giá trị; có thông báo lỗi kết nối; không trắng trang |
| TC-20 | AC-07 | Thủ công | Lượt chưa đánh giá, nhận xét chỉ khoảng trắng | Gửi | Thành công; khối chỉ đọc không hiện dòng nhận xét |

### C. Ràng buộc phía máy chủ (gọi API trực tiếp)

| TC | AC | Tầng | Điều kiện | Bước | Kết quả mong đợi |
|---|---|---|---|---|---|
| TC-21 | AC-05, AC-15 | I | Mẫu, `AAC` đặt `visit_date` = hôm nay − 30 | `POST /api/patient/visit-reviews` `{appointmentId: AAC, serviceScore: 4, doctorScore: 5, comment: "  Tốt  "}` | 201, body `{appointmentId, serviceScore 4, doctorScore 5, comment "Tốt", createdAt}`, không có `doctorId`/`patientId`; dòng `feedback`: `appointment_id`, `patient_id` = hồ sơ của tài khoản, `doctor_id` = `appointment.doctor_id` lúc gửi, `score_service` 4, `score_doctor` 5, `comment` "Tốt", `nps` NULL, `created_at` ≈ now |
| TC-22 | AC-08 | I | Sau TC-21 | `GET /api/patient/visit-reviews` | 200, đúng 1 phần tử của `AAC`, cùng giá trị |
| TC-23 | AC-08 | I | Tài khoản `benhnhan` (có hồ sơ, không đánh giá) và tài khoản không hồ sơ | `GET /api/patient/visit-reviews` | `[]` — không thấy đánh giá của tài khoản mẫu |
| TC-24 | AC-15 | I | Sau TC-21, đổi `appointment.doctor_id` của `AAC` sang bác sĩ khác | Đọc `feedback` | `doctor_id` giữ giá trị lúc gửi (snapshot) |
| TC-25 | AC-07 | U + I | Nhận xét `"   "` | POST | 201, `comment` null (DB NULL) |
| TC-26 | AC-10 | I | `AAC` đã có đánh giá (TC-21) | POST lần 2 (điểm khác) | 409 `REVIEW_EXISTS` "Lượt khám này đã được đánh giá"; DB vẫn 1 dòng, giá trị lần 1 |
| TC-27 | AC-10 | I | `AAC` chưa đánh giá | 2 luồng POST đồng thời (`CountDownLatch`, lặp 5 vòng, xoá `feedback` giữa các vòng) | Mỗi vòng đúng một 201 + một 409 `REVIEW_EXISTS`; không 500; DB 1 dòng |
| TC-28 | AC-10 | U | Repository ném `DataIntegrityViolationException` khi `saveAndFlush` | `create` | `ApiException` 409 `REVIEW_EXISTS` |
| TC-29 | AC-11, GĐ-01 | U | Clock = 2026-12-01 (giờ VN), lượt khám 2026-11-01 | `create` | OK (ngày thứ 30, hết ngày 01/12 vẫn được) |
| TC-30 | AC-11, GĐ-01 | U | Clock = 2026-12-02 00:00 VN, lượt 2026-11-01 | `create` | 422 `REVIEW_EXPIRED` "Đã quá thời hạn đánh giá (30 ngày sau ngày khám)"; không lưu |
| TC-31 | AC-11 | U | Clock = 2026-12-01T23:59 VN (= 16:59 UTC) | `create` | OK — tính theo ngày VN, không theo UTC |
| TC-32 | AC-11 | I | `AAC` đặt `visit_date` = hôm nay − 31 | POST | 422 `REVIEW_EXPIRED`, đúng thông báo; DB không có dòng |
| TC-33 | AC-11 | I | `AAB` (−120 ngày) | POST | 422 `REVIEW_EXPIRED` |
| TC-34 | AC-12 | I | Tài khoản `benhnhan` | POST với `appointmentId` = `AAC` (của tài khoản mẫu) | 404 `RECORD_NOT_FOUND`, body giống hệt POST với id không tồn tại (`999999999`); DB không có dòng |
| TC-35 | AC-12 | I | Tài khoản mẫu, `AAD` (DONE, bệnh án chưa ký) | POST | 404 `RECORD_NOT_FOUND` |
| TC-36 | AC-12 | U + I | `AAC` đổi `status` sang `IN_PROGRESS` (bệnh án vẫn ký) | POST | 404 `RECORD_NOT_FOUND` (U: `EmrServiceTest#reviewableVisit…NotDone`) |
| TC-37 | AC-12 | I | Lượt không có bệnh án (`AAE` NO_SHOW) / lượt sắp tới (`AAG`) | POST | 404 `RECORD_NOT_FOUND` |
| TC-38 | AC-12 | U | Thứ tự kiểm | `reviewableVisit` ném 404 với lượt vừa quá hạn vừa đã đánh giá | 404 (không lộ 422/409 cho lượt không sở hữu) |
| TC-39 | AC-13 | I | — | POST `serviceScore: 0`, `doctorScore: 6` | 400 `VALIDATION_ERROR`, `fields` có `serviceScore` và `doctorScore` |
| TC-40 | AC-13 | I | — | POST thiếu `doctorScore`; POST thiếu `appointmentId` | 400, `fields.doctorScore` / `fields.appointmentId` |
| TC-41 | AC-13 | I | — | POST `comment` 1001 ký tự; và đúng 1000 ký tự (lượt hợp lệ) | 1001 → 400 `fields.comment`; 1000 → 201 |
| TC-42 | AC-13 | I | — | POST `serviceScore: "abc"`; `serviceScore: 4.5` | `"abc"` → 400; `4.5` → không 500 (Jackson ép thành 4) |
| TC-43 | AC-14 | I | Chưa đăng nhập | GET và POST `/api/patient/visit-reviews` | 401 |
| TC-44 | AC-14 | I | Token ADMIN, DOCTOR, RECEPTIONIST, PHARMACIST | GET và POST | 403 (4 vai × 2 endpoint); DB không có dòng |
| TC-45 | AC-14 | Thủ công | Đăng nhập `letan` | Mở `/me/history` | Bị đưa về khu nhân viên như trước, không thấy giao diện đánh giá |

### D. Migration

| TC | AC | Tầng | Bước | Kết quả mong đợi |
|---|---|---|---|---|
| TC-46 | AC-15 | I | DB `qa_visit_review` áp tới V31; đọc `information_schema` | `feedback.nps` nullable; có `score_service` (CHECK 1–5), `patient_id` FK `patient`, `doctor_id` FK `staff`; CHECK `chk_feedback_comment_len`; index `idx_feedback_patient`, `idx_feedback_doctor` |
| TC-47 | AC-13 | I | `INSERT` thẳng `score_service = 6` / comment 1001 ký tự | Bị CHECK chặn (lớp cuối nếu validation bị bỏ qua) |

## 2b. Ánh xạ AC → tầng test (16/16 AC)

VRST = `aftercare/service/VisitReviewServiceTest` (dev, 10), EST = `emr/service/EmrServiceTest` (dev, +3),
VRIT = `aftercare/VisitReviewIntegrationTest` (QA mới, 11 — dev chưa có test tích hợp nên tạo lớp này),
PAI = `patient/PatientAreaIntegrationTest` (hồi quy, có sẵn). Tầng: U = unit, I = integration, T = thủ công / chạy thật.

| AC | Tầng | Test | KQ |
|---|---|---|---|
| AC-01 | I + T | VRIT `createThenListOwnReview` (GET `/api/patient/records`: 3 lượt, thứ tự, trước/sau khi đánh giá); PAI `qaSampleHistoryCountsProfilesAndOwnership`; Chạy thật: không còn cụm lọc | ✅ |
| AC-02 | T | Chạy thật TC-04, TC-05 | ✅ |
| AC-03 | T | Chạy thật TC-11 | ✅ |
| AC-04 | T | Chạy thật TC-13 | ✅ |
| AC-05 | U + I + T | VRST `createsReviewWithSnapshotAndTrimmedComment`; VRIT `createThenListOwnReview` | ✅ |
| AC-06 | T | Chạy thật TC-14/15; server phủ ở AC-13 | ✅ |
| AC-07 | U + I | VRST `createsReviewWithSnapshotAndTrimmedComment`, `blankCommentIsStoredAsNull`; VRIT `createThenListOwnReview`, `blankCommentIsNull` (TC-20 UI chưa chạy thật — 2d) | ✅ |
| AC-07b | T | Chạy thật TC-18/19; 409 server ở AC-10 | ✅ |
| AC-08 | U + I | VRST `mineListsReviewsOfOwnedProfile`, `mineIsEmptyWithoutProfile`; VRIT `createThenListOwnReview`, `listIsScopedToAccount` | ✅ |
| AC-09 | T | Chạy thật TC-12; server ở AC-11 | ✅ |
| AC-10 | U + I | VRST `existingReviewIsConflict`, `raceOnUniqueAppointmentIsConflict`, `otherIntegrityErrorIsRethrown`; VRIT `secondReviewIs409`, `concurrentReviewsOnlyOneWins` (5 vòng, mỗi vòng đúng 201 + 409) | ✅ |
| AC-11 | U + I | VRST `lastDayOfWindowIsAccepted` (clock 23:30 giờ VN ngày 30 — phủ TC-31), `dayAfterWindowIsExpired`; VRIT `expiredVisitIs422` (ngày 31 + AAB) | ✅ |
| AC-12 | U + I | EST `reviewableVisitReturnsSnapshotForDoneSignedVisit`, `reviewableVisitRejectsVisitNotDone`, `reviewableVisitRejectsUnsignedOrOtherAccount`; VRST `notReviewableVisitPropagatesNotFound`; VRIT `foreignUnsignedNotDoneAndMissingAreSame404` (body giống hệt id không tồn tại) | ✅ |
| AC-13 | I | VRIT `validationErrorsHaveFields` (0/6, thiếu trường, 1001/1000 ký tự, "abc", 4.5), `migrationV31Schema` (CHECK ở DB) | ✅ |
| AC-14 | I + T | VRIT `anonymous401AndStaffRoles403` (2 endpoint × ADMIN/DOCTOR/RECEPTIONIST/PHARMACIST) | ✅ |
| AC-15 | U + I | VRST `createsReviewWithSnapshotAndTrimmedComment`; VRIT `createThenListOwnReview` (đọc DB: patient_id, doctor_id, điểm, nps NULL, created_at), `doctorIsSnapshotAtSubmit`, `migrationV31Schema` | ✅ |

## 2c. Output thật của test runner

Lệnh (một lần, unit + integration; worktree không có `.env` nên nạp `.env` của checkout chính, `DB_URL` đè bằng `qa_db.py`):

```
cd .claude/worktrees/visit-review-b0faa4
(set -a; . /d/medischedule/.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url visit-review)"; cd backend && ./mvnw test -Dtest='VisitReviewIntegrationTest,PatientAreaIntegrationTest,VisitReviewServiceTest,EmrServiceTest')
```

```
DB: //localhost:5435/qa_visit_review   (lượt đầu: "Successfully applied 32 migrations ... now at version v31")
[INFO] Tests run: 10, Failures: 0, Errors: 0, Skipped: 0 -- in vn.medischedule.aftercare.service.VisitReviewServiceTest
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 -- in vn.medischedule.aftercare.VisitReviewIntegrationTest
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0 -- in vn.medischedule.emr.service.EmrServiceTest
[INFO] Tests run: 19, Failures: 0, Errors: 0, Skipped: 0 -- in vn.medischedule.patient.PatientAreaIntegrationTest
[INFO] Tests run: 52, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Web: `npm run typecheck` (worktree) exit 0.

Lịch sử: lượt 1 có 1 lỗi ở test QA `doctorIsSnapshotAtSubmit` — lỗi của test (đổi `appointment.doctor_id` vướng FK gộp
`(shift_id, doctor_id)` và `ck_appointment_assigned`); sửa test bỏ cả 3 cột xếp bác sĩ rồi trả lại. Không phải lỗi code.

## 2d. Chạy thật

Backend **bản worktree** chạy ở `:8095` (script nạp `.env` gốc, tự dừng nếu `DB_URL` khác
`jdbc:postgresql://localhost:5435/medischedule`; `CORS_ORIGINS` thêm `:5176`) → Flyway áp **V31 lên DB dev**
("Migrating schema public to version 31"). Web bản worktree `:5176` proxy sang `:8095`. Không đụng backend `:8085` / web
`:5175` đang chạy từ checkout chính (bản cũ, chưa có V31).

| TC | AC | Luồng | KQ |
|---|---|---|---|
| TC-05 | AC-02 | `benhnhan` (chưa có hồ sơ) mở `/me/history` | Đạt — "Tài khoản chưa có hồ sơ khám nào" + "Đặt lịch khám" |
| TC-04 | AC-01/02 | Tài khoản QA mới đăng ký `qa.visitreview@example.com` (BN000015, có hồ sơ, 0 lượt) | Đạt — "Chưa có lần khám nào" + "Đặt lịch khám"; không có `.pt-filters`, không `ant-select` nào trong trang, không có chữ "Không có lượt khám khớp bộ lọc"; tóm tắt hồ sơ "0 lượt" |
| — | AC-08 | Network trang trên | `GET /api/patient/records` 200, `GET /api/patient/visit-reviews` 200 |
| typecheck | — | `npm run typecheck` | exit 0 |

**Lượt 2** — phiên task (được user cho phép) đặt mật khẩu tài khoản mẫu `benhnhan.mau@example.com` bằng mật khẩu demo của
seed trên DB dev. Dữ liệu: `MAU24AAC` 31/10/2026 = hôm nay − 30 (biên ngày 30), `AAB` 02/08, `AAA` 03/02.

| TC | AC | Luồng | KQ |
|---|---|---|---|
| TC-01 | AC-01 | Mở `/me/history` | Đạt — không `.pt-filters`, 0 `ant-select`; 3 lượt AAC → AAB → AAA |
| TC-02 | AC-01 | Tiêu đề năm | Đạt — một nhóm "2026" (cả 3 lượt cùng năm; nhiều năm đã phủ bằng API) |
| TC-06 | hồi quy | Khung tóm tắt | Đạt — Nguyễn Thị Mẫu · BN000003, 12/04/1988 · Nữ, BHYT DN40… hưởng 80% hạn 29/05/2027, dị ứng Penicillin, "3 lượt · gần nhất 31/10/2026" |
| TC-08 | hồi quy | Dòng lượt khám | Đạt — ngày · buổi · bác sĩ · chuyên khoa, ICD + chẩn đoán, pill chỉ định / đơn thuốc / tái khám như trước |
| TC-11 | AC-03 | Lượt AAC (ngày thứ 30) | Đạt — có nút "Đánh giá" |
| TC-12 | AC-09 | AAB, AAA (quá hạn) | Đạt — không nút, không dòng nhắc; vẫn có "Xem hồ sơ" |
| TC-13 | AC-04 | Bấm "Đánh giá" | Đạt — "Ngày khám 31/10/2026 · BS. Trần Minh Khoa · Nhi", "Dịch vụ phòng khám" 5 sao, "Bác sĩ BS. Trần Minh Khoa" 5 sao, "Nhận xét (không bắt buộc)" `0 / 1000` (maxlength 1000), "Đánh giá gửi rồi sẽ không sửa được." (nit nhãn: mục 4) |
| TC-14 | AC-06 | Gửi khi chưa chọn sao | Đạt — "Vui lòng chọn số sao" dưới cả hai phần, không có request POST |
| TC-15 | AC-06 | Chỉ chọn 4 sao dịch vụ | Đạt — chỉ phần Bác sĩ báo lỗi, không POST |
| TC-19 | AC-07b | Tab 1: 4/5 sao + nhận xét, chặn mạng (XHR POST trỏ sang cổng đóng), gửi | Đạt — hộp vẫn mở, giữ 4/5 sao và nhận xét, thông báo "Không kết nối được máy chủ" |
| TC-16 | AC-05, AC-08 | Tab 2: 4/5 sao, nhận xét "␣␣Bác sĩ tận tâm (QA)␣␣", gửi | Đạt — hộp đóng, "Cảm ơn bạn đã đánh giá"; lượt AAC hiện khối chỉ đọc (`ant-rate-disabled`) 4 / 5 sao + "Bác sĩ tận tâm (QA)" đã bỏ khoảng trắng; không còn nút nào trong lượt |
| TC-18 | AC-07b | Tab 1 (hộp mở từ trước), bấm gửi lần nữa | Đạt — POST 409, hộp vẫn mở, giữ nguyên giá trị, thông báo "Lượt khám này đã được đánh giá"; GET visit-reviews tải lại, lượt phía sau hiện đánh giá của tab 2 |
| TC-17 | AC-08 | Tải lại trang | Đạt — vẫn hiện 4/5 sao + nhận xét, không nút |
| TC-07 | hồi quy | "Xem hồ sơ" ở lượt đã đánh giá | Đạt — mở `/me/records/6` (MAU24AAC, "Bác sĩ đã ký"); link 3 lượt `/me/records/6,5,4` |
| TC-09 | hồi quy | 360×800 | Đạt — `scrollWidth` 360, khối đánh giá xuống dòng gọn (ảnh lúc chạy) |
| TC-45 | AC-14 | `letan` mở `/me/history` | Đạt — bị đưa về `/admin/bookings`, không thấy Lịch sử khám / hộp đánh giá |
| DB | AC-15 | Đọc `feedback` trên DB dev | Đạt — `appointment_id` 6, `patient_id`/`doctor_id` = của lịch, 4 / 5, comment đã trim, `nps` NULL, `created_at` 16:03 +07 |
| TC-20 | AC-07 | Nhận xét chỉ khoảng trắng | Chưa chạy thật — DB dev không còn lượt trong hạn chưa đánh giá; đã phủ bằng VRST `blankCommentIsStoredAsNull` + VRIT `blankCommentIsNull` |

Dữ liệu QA để lại trên DB dev: đánh giá của lượt `MAU24AAC` (4/5, "Bác sĩ tận tâm (QA)" — bất biến, không có API xoá);
tài khoản bệnh nhân `qa.visitreview@example.com` (hồ sơ BN000015, SĐT 0977000891, mật khẩu = mật khẩu demo của seed);
mật khẩu tài khoản mẫu đã đổi (phiên task); schema V31. Đã dừng server `:8095`/`:5176`, xoá file tạm `web/vite.qa.config.ts`.

## 3. Regression Check

- `PatientAreaIntegrationTest` 19/19 (Lịch sử khám, hồ sơ chi tiết, file kết quả, lịch hẹn, hủy) — `EmrService`,
  `AppointmentService` đổi không ảnh hưởng.
- `EmrServiceTest` 12/12 (gồm 9 test cũ của history/detail/labFile).
- `GET /api/patient/records` không đổi trước/sau khi có đánh giá (VRIT `createThenListOwnReview`).

## 4. Open Issues

- Không có lỗi chặn.
- Nit (không chặn, AC-04): nhãn sao bác sĩ hiện "Bác sĩ BS. Trần Minh Khoa" (lặp vì `doctorName` đã có tiền tố "BS.").
  Spec ghi "Bác sĩ <tên>"; nếu muốn gọn thì bỏ tiền tố hoặc chỉ hiện `doctorName` — để phiên task quyết.

## 5. Tự chấm cổng kịch bản (qa-process.md §3.4)

| # | Mục | KQ | Bằng chứng |
|---|---|---|---|
| 1 | Mọi AC có đúng một dòng ánh xạ | Đạt | 2b: 16 dòng = AC-01…AC-15 + AC-07b |
| 2 | AC có logic backend / race / migration / phân quyền ánh xạ I hoặc U | Đạt | AC-05, 07, 08, 10 (race), 11, 12, 13, 14 (quyền), 15 (migration) đều có I/U; AC chỉ T là hiển thị client |
| 3 | AC Thủ công có steps + expected | Đạt | TC-01…TC-20, TC-45 đủ điều kiện/bước/kết quả |
| 4 | Không AC mơ hồ | Đạt | Biên 30 ngày chốt bởi GĐ-01 (TC-29…31); bác sĩ đánh giá = bác sĩ phụ trách (GĐ-05) |
| 5 | Endpoint mới có integration qua HTTP theo luồng thật | Đạt | GET/POST `/api/patient/visit-reviews` qua `MockMvc`, đăng nhập `/api/auth/login`, `appointmentId` lấy từ `GET /api/patient/records`; ngoại lệ SQL (ngày/status) ghi ở §0 |

Kết quả: đạt 5/5 — kịch bản phiên task duyệt 30/11/2026; phase `qa-run`.
