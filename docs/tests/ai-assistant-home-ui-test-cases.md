# TEST REPORT: Trợ lý AI MediSchedule mobile prototype

- **Verdict:** PASSED (kiểm thử UI thủ công)
- **Reviewer:** QA Engineer
- **Phạm vi:** `C:\Users\azhai\Downloads\code.html`, prototype HTML tĩnh; không có API/DB.

## 1. Test Summary

- **Total:** 5 test cases | **Passed:** 5 | **Failed:** 0

## 2b. Ánh xạ AC → tầng test

| AC | Tầng test | File spec / test | Kết quả |
|---|---|---|---|
| AC-01: Home có hero, 3 lối tắt, chuyên khoa, composer và nav theo tham chiếu | Thủ công | `code.html::TC-01` | Pass |
| AC-02: Home/chat hiển thị trên kích thước mobile và không tràn ngang | Thủ công | `code.html::TC-02` | Pass |
| AC-03: Prompt/CTA mở chat đúng nội dung; gửi tin tạo user message và phản hồi | Thủ công | `code.html::TC-03` | Pass |
| AC-04: Tạo chat mới giữ màn chat, xóa nội dung cũ và hủy phản hồi đang chờ | Thủ công | `code.html::TC-04` | Pass |
| AC-05: Màn ẩn không nhận focus; tab chưa có đích không điều hướng sai; cho phép zoom | Thủ công | `code.html::TC-05` | Pass |

## 2c. Output test runner

N/A: prototype HTML độc lập, không cấu hình test runner tự động. Diagnostics của VS Code: không có lỗi.

## 2d. Chạy thật

DB/backend: Không áp dụng. Mở prototype tĩnh qua localhost trong browser tích hợp.

| AC | Luồng đã đi | Kết quả | Ghi chú |
|---|---|---|---|
| AC-01 | Mở home ở 504×900 | Đạt | Hero, 3 action cards, chuyên khoa, composer/nav cùng hiển thị |
| AC-02 | Đổi viewport 390×844 và 1280×900 | Đạt | Không tràn ngang; shell desktop được căn giữa; nội dung mobile cuộn được |
| AC-03 | Chọn lối tắt → nhập/gửi tin → quay lại; nhấn CTA đặt lịch | Đạt | Có prompt đặt lịch tương ứng và phản hồi hiển thị trong chat |
| AC-04 | Gửi tin → tạo chat mới ngay → chờ 650ms → gửi tin trong phiên mới | Đạt | Chat mới chỉ có lời chào; phản hồi cũ không xuất hiện; phản hồi phiên mới vẫn hoạt động |
| AC-05 | Kiểm tra trạng thái ban đầu/chuyển màn và các tab chưa hỗ trợ | Đạt | `inert`/`aria-hidden` khớp; 3 tab disabled; viewport meta không khóa zoom |

## 3. Regression Check

- Chuyển home/chat, composer home/chat, quick replies, file picker affordance và nút quay lại đã được kiểm.
- Không thay đổi backend, API, schema hoặc ứng dụng React trong repo.

## 4. Open Issues

- Cổng code-review còn **BLOCKED**: file đích ở ngoài Git repo, không có base/diff để reviewer độc lập cấp LGTM. Không có finding Critical/Major mới trong lần rà tĩnh cuối; QA UI vẫn pass.
