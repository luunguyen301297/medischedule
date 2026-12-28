# TEST CASES & BÁO CÁO NGHIỆM THU QA: Lô 3 — Login-First, Trợ lý AI Cá nhân hóa từ Hồ sơ & Trung tâm Chăm sóc Khách hàng

- **Task / Feature:** `mobile-ai-customer-care`
- **BA Spec đối chiếu:** `docs/tasks/mobile-ai-customer-care-ba-spec.md` (`AC-01`..`AC-16`, `GĐ-01`..`GĐ-04`)
- **Tech Design đối chiếu:** `docs/design/mobile-ai-customer-care-tech-design.md`
- **UX Spec đối chiếu:** `docs/design/mobile-ai-customer-care-ux-spec.md`

## 1. Ma trận Kịch bản Kiểm thử theo Tiêu chí Nghiệm thu (BDD Test Matrix)

| Mã TC | Ánh xạ AC | Kịch bản kiểm thử | Loại kiểm thử | Kết quả kỳ vọng | Trạng thái |
|---|---|---|---|---|---|
| `TC-L3-01` | `AC-01` | Mở ứng dụng khi chưa có `JWT` hoặc điều hướng trực tiếp vào route nội bộ (`/assistant`, `/appointments`, `/ai-chat`, `/support-chat`) | Widget Test + Chrome Web | `GoRouter` tự động đưa thẳng về `/login`, không lộ `NavigationBar` 4 Tab và không gọi API chế độ Khách | **PASS** |
| `TC-L3-02` | `AC-02` | Đăng nhập tài khoản `PATIENT` thành công vào thẳng `/assistant`; bấm **Đăng xuất** ở Tab Tài khoản hoặc nhận `401` từ API | Widget Test + Unit Test + Live API | Lưu `JWT`, mở thẳng Tab 1; khi Đăng xuất hoặc `401` thì xóa token, đóng stream SSE, xóa lịch nhắc trên máy và đưa thẳng về `/login` | **PASS** |
| `TC-L3-03` | `AC-03` | Kiểm tra bố cục Tab 1 (`AssistantHomeScreen`) sau đăng nhập | Widget Test + Chrome Web | Đã gỡ bỏ hoàn toàn khối *"Chuyên khoa khám"* (lưới 2×2, nút *"Xem tất cả"*) và bỏ tiêu đề/khối *"Mô tả triệu chứng"* tĩnh | **PASS** |
| `TC-L3-04` | `AC-04` | Bệnh nhân có bệnh án đã ký (`Viêm họng cấp`) và đơn thuốc đang uống (`Paracetamol 500mg`, `Vitamin C 1000mg`) mở màn Home | Widget Test + Live API (`records/summary`, `medication-reminders`) | Thẻ AI mở lời hỏi thăm cá nhân hóa nhắc đúng tên thuốc và chẩn đoán gần nhất kèm 3 chip phản hồi 1 chạm | **PASS** |
| `TC-L3-05` | `AC-05` | Bệnh nhân mới đăng ký chưa có lịch sử bệnh án và chưa có đơn thuốc mở màn Home | Widget Test + Live API (`moitinh.qa@medischedule.local`) | Hiển thị thẻ chào đón bệnh nhân mới thân thiện kèm các chip gợi ý mở đầu phù hợp | **PASS** |
| `TC-L3-06` | `AC-06` | Bật/tắt công tắc ngữ cảnh hồ sơ trong `/ai-chat` và bấm *"Ngừng dùng hồ sơ & xóa hội thoại"* | Widget Test | Khi bật gửi `usePatientContext: true` kèm `JWT`; khi bấm thu hồi thì tắt công tắc (`false`), xóa toàn bộ bong bóng chat cũ | **PASS** |
| `TC-L3-07` | `AC-07` | Trò chuyện AI qua SSE (`POST /api/public/ai/chat/stream`) nhận `delta` -> `done`; và kiểm thử dự phòng khi `ollama` tắt (`503 AI_UNAVAILABLE`) | Widget Test + Live API `:8085` | Hiện chữ chạy `delta` mượt, không treo spinner khi `503` mà hiện thông báo tiếng Việt kèm nút *"Thử gửi lại"* và *"Chat với Nhân viên CSKH"* | **PASS** |
| `TC-L3-08` | `AC-08` | Chọn ảnh vùng da đính kèm câu hỏi trong `/ai-chat` | Widget Test | Hiển thị ảnh thu nhỏ chờ gửi & trong bong bóng chat, mã hóa `base64` thuần (không kèm tiền tố `data:`) gửi trong trường `image` | **PASS** |
| `TC-L3-09` | `AC-09` | Nhận `ChatReply` có `doctors`, `booking` (`BookingDraft`) và trường hợp `emergency = true` | Widget Test | Hiển thị thẻ bác sĩ gợi ý (kèm nhãn *"Đã từng khám cho bạn"*), bấm 1 chạm *"Xác nhận đặt lịch ngay"* tạo lịch thật và mở `QrPassSheet`; khi `emergency = true` hiện hộp cảnh báo đỏ gọi `115` | **PASS** |
| `TC-L3-10` | `AC-10` | Badge tin chưa đọc CSKH (`customerUnread > 0`) trên AppBar & thẻ Home; bấm chuyển tiếp từ khung chat AI sang `/support-chat` | Widget Test + Live API | Hiện đúng badge `"1"` trên icon CSKH và `"1 tin phản hồi mới"` trên thẻ Home; chuyển tiếp mượt kèm bản nháp câu hỏi | **PASS** |
| `TC-L3-11` | `AC-11` | Mở `/support-chat`: tải hội thoại, tự động `markRead`, gửi tin nhắn mới và nhận tin nhắn nhân viên qua luồng SSE `GET /api/public/support/stream` | Widget Test + Live API `:8085` | Tin nhắn mới của bệnh nhân lưu DB (`200`), `customerUnread` về `0` sau `POST /read`, tin nhắn `STAFF` qua SSE hiển thị tức thì không cần tải lại | **PASS** |
| `TC-L3-12` | `AC-12` | Đánh giá chất lượng Bác sĩ & Dịch vụ (`1–5 sao`) cho lượt khám `DONE` trong hạn `30` ngày; kịch bản chấm điểm thấp (`<= 3 sao`) | Widget Test + Live API `:8085` | `POST /api/patient/visit-reviews` lưu thành công; khi chấm `2 sao` tự động mở hộp cầu thị kèm nút *"Nhắn tin trực tiếp với Nhân viên CSKH"* điền sẵn mã lượt khám | **PASS** |
| `TC-L3-13` | `AC-13` | Kiểm tra lượt khám `DONE` đã đánh giá (chặn đánh giá trùng `409`) hoặc quá hạn `30` ngày | Widget Test + Live API `:8085` | Ẩn khỏi thẻ nhắc chờ đánh giá trên Home, hiển thị số sao chỉ đọc trên Tab `Lịch hẹn`, API chặn `409` nếu gửi trùng | **PASS** |
| `TC-L3-14` | `AC-14` | Hiển thị Tổng đài Hotline, Giờ làm việc và Địa chỉ phòng khám trên Home, Chat CSKH và Tab Tài khoản | Widget Test + Live API (`/api/public/site-content/homepage`) | Hiển thị đúng Hotline (hoặc fallback chuẩn `1900 6868`), khung giờ làm việc và địa chỉ phòng khám | **PASS** |
| `TC-L3-15` | `AC-15` | Chạy `scripts/seed-mobile-qa.ps1` (UTF-8 with BOM) kiểm tra dữ liệu mẫu tự động cho `benhnhan.qa@medischedule.local` | Live Seeder + SQL/API Check | Sinh đủ bệnh án đã ký (`Viêm họng cấp`), đơn thuốc đang uống (`Paracetamol 500mg`, `Vitamin C 1000mg`), lượt khám `DONE` chưa đánh giá và hội thoại CSKH `customerUnread = 1` tiếng Việt chuẩn dấu | **PASS** |
| `TC-L3-16` | `AC-16` | Kiểm tra giao diện phẳng (`elevation = 0`), màu nhấn `#0E7490`, vùng chạm `>= 48dp` và tỷ lệ chữ `130%` (`textScaler = 1.3`) trên màn `360×800` | Widget Test (`widget_test`, `booking_mvp_test`, `ai_customer_care_test`) | `0` lỗi `RenderFlex overflowed`, `elevation == 0` trên toàn bộ Card/AppBar/NavigationBar/BottomSheet | **PASS** |

## 2. Kết quả Phân tích Tĩnh & Bộ Kiểm thử Tự động Flutter

- `flutter analyze`: **`No issues found!`** (`0` errors, `0` warnings, `0` infos).
- `flutter test` (`14/14` test suites/cases trên 4 tệp `auth_and_network_test.dart`, `widget_test.dart`, `booking_mvp_test.dart`, `ai_customer_care_test.dart`): **`100% All tests passed!`**.
