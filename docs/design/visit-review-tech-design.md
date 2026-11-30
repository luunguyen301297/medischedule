# TECHNICAL DESIGN: Đánh giá lượt khám và bỏ cụm lọc Lịch sử khám

- **Spec:** `docs/tasks/visit-review-ba-spec.md` (Approved)
- **Target Component/Layer:** Fullstack — backend module `aftercare` (mới có code), `emr`, `booking` (1 method đọc);
  web `features/patient`.
- **Nhánh:** cắt từ `origin/main` (local `main` đang chậm, `origin/main` đã có V30) → migration mới là **V31**.

## 1. Quyết định chính

| Vấn đề | Lựa chọn | Lý do |
|---|---|---|
| Lưu ở đâu | Dùng lại bảng `feedback` (V6, module `aftercare`, UC P5 "Khảo sát sau khám") | Bảng đã có `appointment_id UNIQUE`, `score_doctor`, `comment`, đúng ý nghĩa; chưa có code nào ghi/đọc (không repository/service), nên mở rộng an toàn. Tạo bảng mới sẽ trùng nghĩa |
| Điểm "dịch vụ" | Thêm cột `score_service`; `nps` bỏ NOT NULL | Spec chốt một điểm dịch vụ chung (GĐ-03); các cột chi tiết cũ (`score_reception`…, `nps`) để NULL, giữ cho khảo sát chi tiết sau này |
| Snapshot bác sĩ / bệnh nhân (AC-15) | Thêm `patient_id`, `doctor_id` vào `feedback` | Thống kê theo bác sĩ không phải join qua appointment; bác sĩ ghi tại thời điểm gửi |
| Hướng phụ thuộc module | `aftercare` → `emr` (service) ; `emr` không biết `aftercare` | Tránh vòng phụ thuộc. Vì vậy API lịch sử khám **không đổi**; web gọi thêm API danh sách đánh giá và ghép theo `appointmentId` |
| Hạn 30 ngày | Server là nguồn sự thật (AC-11). Web tự tính để ẩn/hiện nút (AC-03/09) bằng hằng số `REVIEW_WINDOW_DAYS = 30` và ngày khám | Lệch múi giờ trình duyệt chỉ ảnh hưởng hiển thị nút ở ngày biên; server vẫn chặn đúng. Đổi hạn thì sửa 2 hằng số (BE + web) — ghi chú chéo trong code |
| Chống gửi trùng (AC-10) | `UNIQUE (appointment_id)` có sẵn; service kiểm trước, bắt `DataIntegrityViolationException` khi đua → cùng lỗi 409 | Ràng buộc DB là lớp cuối, không cần lock |

## 2. Database Schema Changes

`V31__feedback_visit_review.sql`:

```sql
ALTER TABLE feedback ALTER COLUMN nps DROP NOT NULL;
ALTER TABLE feedback ADD COLUMN score_service SMALLINT CHECK (score_service BETWEEN 1 AND 5);
ALTER TABLE feedback ADD COLUMN patient_id BIGINT REFERENCES patient (id);
ALTER TABLE feedback ADD COLUMN doctor_id  BIGINT REFERENCES staff (id);
ALTER TABLE feedback ADD CONSTRAINT chk_feedback_comment_len CHECK (comment IS NULL OR char_length(comment) <= 1000);
CREATE INDEX idx_feedback_patient ON feedback (patient_id);
CREATE INDEX idx_feedback_doctor  ON feedback (doctor_id, created_at DESC);  -- cho màn thống kê Admin (task sau)
```

- Cột mới nullable vì bảng có thể đã có dòng cũ (thực tế chưa có code ghi); bắt buộc giá trị ở tầng service.
- Entity `aftercare.domain.Feedback`: thêm `scoreService`, `patientId`, `doctorId`; `nps` đổi `short` → `Short`.
- Không có dữ liệu mock (memory "Mock data vào Flyway"): đánh giá do bệnh nhân tự tạo khi test; dữ liệu lượt khám mẫu đã
  có ở V24.

## 3. Processing Flow

**Gửi đánh giá** `POST /api/patient/visit-reviews`

1. `VisitReviewController` (`aftercare.web`, `@PreAuthorize("hasRole('PATIENT')")`) nhận `CreateVisitReview`
   (`@Valid`: `appointmentId` NotNull, `serviceScore`/`doctorScore` NotNull + `@Min(1) @Max(5)`, `comment`
   `@Size(max = 1000)`) → AC-13 qua handler validation sẵn có (`fields`).
2. `VisitReviewService.create(userId, req)` (`@Transactional`):
   - `emrService.reviewableVisit(userId, appointmentId)` → `ReviewableVisit(appointmentId, patientId, doctorStaffId,
     visitDate)`. Method mới của `EmrService`: dùng lại `requireRecord` (bệnh án đã ký + sở hữu) **và** kiểm thêm
     `row.status() == "DONE"` (đúng điều kiện của `findHistoryRows`); sai bất kỳ → 404 `RECORD_NOT_FOUND` (AC-12).
     `doctorStaffId` lấy qua method mới `AppointmentService.doctorStaffId(appointmentId)` (đọc `Appointment.doctorId`)
     — `AppointmentRow` chỉ có `doctorUserId`, không thêm field vào record dùng chung.
   - `today = LocalDate.now(clock)` (clock `Asia/Ho_Chi_Minh` như `EmrService`); `today > visitDate + 30` → 422
     `REVIEW_EXPIRED` "Đã quá thời hạn đánh giá (30 ngày sau ngày khám)" (AC-11, GĐ-01).
   - `feedbacks.existsByAppointmentId` → 409 `REVIEW_EXISTS` "Lượt khám này đã được đánh giá" (AC-10).
   - `comment` trim, rỗng → null (AC-07). Lưu `Feedback` (`scoreService`, `scoreDoctor`, `comment`, `patientId`,
     `doctorId`, `appointmentId`); `saveAndFlush` trong try, `DataIntegrityViolationException` → cùng 409 (AC-10 đua).
3. Trả `201` + `VisitReview`.

**Danh sách đánh giá** `GET /api/patient/visit-reviews`: `patients` của tài khoản lấy qua `PatientService.ownedBy`
(chưa có hồ sơ → `[]`), `feedbacks.findByPatientIdOrderByCreatedAtDesc(patientId)` → `List<VisitReview>`.

**Web** (`HistoryPage`):

- Bỏ `form.pt-filters`, state `specialty`/`year`, `specialtyOptions`/`yearOptions`, `shown`; `groups` nhóm trực tiếp
  `visits`; bỏ nhánh "Không có lượt khám khớp bộ lọc" (AC-01, AC-02). Xoá CSS `.pt-filters` nếu không còn ai dùng.
- Query thứ hai `['patient', 'visit-reviews']` → `Map<appointmentId, VisitReview>`; truyền vào `VisitItem`.
- `VisitItem`: có review → khối chỉ đọc `Rate disabled` hai dòng "Dịch vụ" / "Bác sĩ" + nhận xét (AC-08); không có và
  `canReview(visitDate)` → nút "Đánh giá" (AC-03); quá hạn → không hiện gì (AC-09). Query đánh giá lỗi → không hiện nút
  và khối đánh giá, không chặn danh sách.
- Component mới `components/ReviewDialog.tsx` (Modal + Form): tiêu đề ngày khám · bác sĩ · chuyên khoa, `Form.Item`
  `serviceScore` / `doctorScore` (`Rate`, rule required "Vui lòng chọn số sao"), `comment` (`Input.TextArea`
  `maxLength=1000 showCount`), dòng nhắc "Đánh giá gửi rồi sẽ không sửa được" (AC-04, AC-06). `useMutation` → thành
  công: `message.success('Cảm ơn bạn đã đánh giá')`, đóng, invalidate `['patient','visit-reviews']` (AC-05); lỗi:
  giữ modal và giá trị, `message.error(errorMessage(e))`, invalidate cùng query (AC-07b). `Rate` của antd nhận
  `id/value/onChange` nên dùng thẳng trong `Form.Item`.
- `api.ts`: type `VisitReview`, `patientApi.visitReviews()`, `patientApi.createVisitReview(body)`.

## 4. API Contract Overview

| Method | Path | Body / Response | Lỗi |
|---|---|---|---|
| GET | `/api/patient/visit-reviews` | `200 VisitReview[]` | 401/403 |
| POST | `/api/patient/visit-reviews` | body `{appointmentId, serviceScore, doctorScore, comment?}` → `201 VisitReview` | 400 `VALIDATION_ERROR` (fields), 404 `RECORD_NOT_FOUND`, 409 `REVIEW_EXISTS`, 422 `REVIEW_EXPIRED`, 401/403 |

`VisitReview = {appointmentId, serviceScore, doctorScore, comment|null, createdAt}` (createdAt giờ VN, như các
`OffsetDateTime` khác trong emr). Không trả `doctorId`/`patientId` cho bệnh nhân.

Mã lỗi/HTTP status theo `ApiException`: có sẵn `badRequest`/`notFound`/`unauthorized`; 409 và 422 dùng constructor
`new ApiException(HttpStatus.CONFLICT | UNPROCESSABLE_ENTITY, code, message)`, không tạo kiểu exception mới.

## 5. Permission Model

- Cả hai endpoint: `@PreAuthorize("hasRole('PATIENT')")` ở class (AC-14); người dùng lấy từ JWT
  (`@AuthenticationPrincipal AuthUser me`), body không mang `patientId`.
- Sở hữu: kiểm qua `EmrService.reviewableVisit` (hồ sơ thuộc tài khoản) — mọi sai đều 404 như không tồn tại (AC-12).
- Danh sách chỉ trả đánh giá của hồ sơ thuộc tài khoản. Không endpoint nào cho bác sĩ/Admin trong task này (GĐ-04).

## 6. Risks & Edge Cases

| Case | Xử lý |
|---|---|
| Gửi đồng thời hai lần | UNIQUE + bắt `DataIntegrityViolationException` → 409 (AC-10) |
| Lượt khám `DONE` nhưng bệnh án chưa ký / bệnh án đã ký nhưng chưa `DONE` | `reviewableVisit` kiểm cả hai → 404 (AC-12) |
| Lượt khám không có bác sĩ (`doctor_id` NULL) | Không thể xảy ra với lượt có bệnh án đã ký; nếu gặp thì vẫn lưu `doctor_id` NULL, không chặn bệnh nhân |
| Ngày biên 30 | Server so `today.isAfter(visitDate.plusDays(30))` theo giờ VN; web dùng cùng phép tính theo ngày local |
| Hồi quy Lịch sử khám | API `GET /api/patient/records` không đổi; chỉ đổi render web |
| Vòng phụ thuộc module | `aftercare` gọi `EmrService`, `PatientService`; `emr` không import `aftercare` |

## 7. Test

- Unit `VisitReviewServiceTest` (Mockito, clock cố định): tạo thành công + trim comment; đã có → 409; quá hạn (ngày 31)
  → 422, đúng ngày 30 → OK; `reviewableVisit` ném 404 → truyền nguyên; đua (`DataIntegrityViolationException`) → 409.
- Unit `EmrServiceTest` (nếu có file): `reviewableVisit` từ chối lượt chưa `DONE`.
- Tích hợp (DB `qa_*`): POST/GET với user PATIENT có lượt khám mẫu V24; user khác → 404; role DOCTOR → 403; validation
  400 có `fields`.
- Web: `npm run typecheck`; kiểm tay trên trình duyệt `/me/history`.

## 8. File dự kiến

Backend: `V31__feedback_visit_review.sql`, `aftercare/domain/Feedback.java`, `aftercare/repository/FeedbackRepository.java`,
`aftercare/dto/VisitReviewDtos.java`, `aftercare/service/VisitReviewService.java`, `aftercare/web/VisitReviewController.java`,
`emr/service/EmrService.java` (+`reviewableVisit`), `emr/dto/EmrDtos.java` (+`ReviewableVisit`),
`booking/service/AppointmentService.java` (+`doctorStaffId`), test. Web: `features/patient/api.ts`,
`pages/HistoryPage.tsx`, `components/ReviewDialog.tsx`, `patient.css`. Docs: `docs/modules.md` (aftercare "Có code").
