# TECH REVIEW REPORT: Đánh giá lượt khám và bỏ cụm lọc Lịch sử khám

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — AC-01…AC-15 và AC-07b đều có phần đáp ứng; GĐ-01…GĐ-06 được theo (hạn theo giờ VN,
  chỉ trang Lịch sử khám, một điểm dịch vụ chung, không sửa/xoá, bác sĩ phụ trách lượt khám). Không có phần thừa scope.
- **Kiến trúc & Pattern:** Đạt — dùng lại bảng `feedback` sẵn có thay vì tạo bảng trùng nghĩa; phụ thuộc một chiều
  `aftercare → emr/patient/booking` qua service.
- **Dữ liệu & API Contract:** Đạt — 2 endpoint đơn giản, không cần contract chi tiết; index đủ cho truy vấn theo
  bệnh nhân và cho thống kê sau.
- **Bảo mật & Phân quyền:** Đạt — role PATIENT ở class, chủ sở hữu lấy từ JWT, mọi sai sở hữu/trạng thái trả 404.

## 2. Danh sách hành động (Action Items)

1. **Race ở AC-10:** bắt `DataIntegrityViolationException` quanh `saveAndFlush` rồi **ném lại** `ApiException` 409 (không
   nuốt lỗi rồi trả thành công) — transaction đã bị đánh dấu rollback-only. Chỉ map sang 409 khi vi phạm đúng unique
   `appointment_id`; lỗi ràng buộc khác (CHECK) để handler chung xử lý.
2. **`reviewableVisit` phải kiểm `status = DONE`** ngoài điều kiện bệnh án đã ký của `requireRecord` — không sửa
   `requireRecord` (đang dùng cho `detail`/`labFile`, đổi sẽ đổi hành vi trang Hồ sơ khám).
3. **Entity `Feedback`:** `nps` thành `Short` (nullable) cùng commit với V31, nếu không `ddl-auto: validate` vẫn qua
   nhưng insert sẽ ghi `0` vào `nps` — sai nghĩa.
4. **`createdAt` trả về theo giờ VN** như `EmrService.clinicTime`, để web hiện đúng ngày gửi.
5. **Hằng số 30 ngày** đặt một chỗ mỗi phía (`VisitReviewService.REVIEW_WINDOW_DAYS`, `labels.ts` phía web), comment
   trỏ chéo nhau.
6. Migration lấy số **V31** sau khi `git fetch` và cắt nhánh từ `origin/main` (local `main` đang chậm 2 commit).
