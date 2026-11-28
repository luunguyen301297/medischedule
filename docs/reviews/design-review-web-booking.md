# TECH REVIEW REPORT: Đặt lịch khám từ trang chủ

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt. AC-01..20 đều có phần đáp ứng; GĐ-01..08 theo đúng. AC-14 "ngừng nhận đặt lịch" do
  `catalog.bookingDoctor` ném `DOCTOR_UNAVAILABLE` (thông báo khác chữ spec nhưng đúng ý) — chấp nhận.
- **Kiến trúc & Pattern:** Đạt. Hai endpoint như `DoctorRequestController`; dùng chung `place(...)` với đặt hộ.
- **Dữ liệu & API Contract:** Đạt. Migration nhỏ, không cần `contract` (không set `needs_db_detail/needs_api_detail`).
- **Bảo mật & Phân quyền:** Đạt. Response public gọn; danh tính bệnh nhân từ JWT.

## 2. Danh sách hành động (Action Items)

1. Giữ thứ tự khóa của `createByStaff`: khóa ca khám (nếu có bác sĩ) → `lockPhone` → đếm lịch chờ → tìm/tạo hồ sơ →
   lưu. Tìm/tạo hồ sơ phải sau `lockPhone`.
2. Tự xếp giờ: lọc giờ đã qua khi ngày khám là hôm nay (cùng điều kiện `!t.isAfter(now)` như `slots`). Kiểm
   `maxPatients` trước khi chọn giờ. Hết giờ → 409 `DOCTOR_FULL` với đúng thông báo AC-13; đặt hộ vẫn `SHIFT_FULL`.
3. Rate limit gọi trong controller trước service (không giữ transaction khi từ chối); đếm cả lần bị từ chối nghiệp vụ.
   Clock của limiter đổi được trong test.
4. `createByStaff` phải giữ nguyên hành vi (mã lỗi, `SLOT_REQUIRED`); test đặt hộ hiện có phải xanh không sửa.
5. Đổi `AppointmentRow` chỉ thêm field cuối; sửa mọi chỗ khởi tạo record trong test.
6. FE: `onOk` của `modal.confirm` không được trả promise reject (bắt lỗi, báo, đóng hộp).
