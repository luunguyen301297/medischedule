# TECH REVIEW REPORT: Module Dược sĩ — DS0–DS3

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — design bám đủ luồng đăng nhập, cấp phát đơn, tồn kho/lô, thay thế chờ bác sĩ duyệt, bán lẻ tạo hóa đơn chưa thanh toán, lịch sử cấp phát và quyền truy cập.
- **Kiến trúc & Pattern:** Đạt — module độc lập `pharmacy`, service xử lý giao dịch, controller mỏng, DTO không trả entity JPA, frontend theo feature và shared axios.
- **Dữ liệu & API Contract:** Đạt — tái dụng đủ bảng V6; bổ sung hai bảng hỗ trợ kiểm kê và đề nghị mua hàng cần migration rõ ràng.
- **Bảo mật & Phân quyền:** Đạt — API phân role `ADMIN/PHARMACIST`; bác sĩ duyệt thay thế dùng role riêng; không cho vai trò khác truy cập khu Dược sĩ.

## 2. Danh sách hành động

- Chặn cấp phát hai dược sĩ cùng đơn bằng lock đơn và kiểm trạng thái trong transaction.
- Khóa lô theo thứ tự FEFO và trừ tồn có điều kiện để chống trừ âm và race condition.
- Không tích hợp cổng đơn thuốc quốc gia thật trong giai đoạn này; lưu `national_rx_code` nếu có.
- Tạo hóa đơn bán lẻ ở trạng thái `UNPAID`; không thu tiền trong module Dược sĩ.
- Không sửa migration V1–V22 đã chạy; lấy revision tiếp theo từ `origin/main` ngay trước commit.
- Thuộc tính quantity và thay đổi kiểm kê phải có lịch sử audit tối thiểu qua bảng điều chỉnh kho.
