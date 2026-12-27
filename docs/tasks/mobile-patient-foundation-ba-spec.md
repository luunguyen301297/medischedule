# BA SPEC: Lô 1 — Khởi tạo Ứng dụng Di động Bệnh nhân, Hệ thống Giao diện & Khung Điều hướng

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Trung bình
- **Domain:** Ứng dụng di động cho Khách & Bệnh nhân (`mobile`)

## 1. Tổng quan & Mục tiêu

Xây dựng nền tảng đầu tiên (Lô 1) cho ứng dụng di động Flutter (`medischedule_app` tại thư mục `mobile/`) phục vụ riêng cho hai nhóm đối tượng là **Khách chưa đăng nhập** và **Bệnh nhân có tài khoản**. Ứng dụng tái sử dụng hoàn toàn hệ thống `API` hiện có của bản Web mà không thay đổi bất kỳ logic hay lược đồ `DB` nào ở phía `backend`.

Giá trị nghiệp vụ đạt được sau Lô 1:
- Thiết lập bộ nhận diện giao diện di động đồng nhất 100% với bản Web của phòng khám (giao diện phẳng, không đổ bóng, màu nhấn xanh y tế duy nhất `#0E7490`, phông chữ `Be Vietnam Pro`, tương phản cao và vùng chạm tối thiểu `48dp` thân thiện với người bệnh và người lớn tuổi).
- Sẵn sàng khung điều hướng 4 khu vực chính theo định hướng **AI-first** đồng bộ bản Web (`Trợ lý y tế`, `Lịch hẹn`, `Hồ sơ khám`, `Tài khoản`), cho phép Khách vào thẳng màn hình Trợ lý y tế để hỏi triệu chứng hoặc đặt lịch mà không bị chặn bởi màn hình bắt buộc đăng nhập.
- Kết nối thông suốt với máy chủ `backend` hiện có, tự động đính kèm mã xác thực an toàn, đọc đúng thông báo lỗi tiếng Việt từ máy chủ và kiểm chứng dữ liệu trực tiếp qua danh mục chuyên khoa đang hoạt động (`GET /api/public/specialties`).

## 2. Danh sách User Stories

- **US-01 (Khởi động AI-first không rào cản cho Khách):** Với vai trò là khách chưa có tài khoản, tôi muốn mở ứng dụng và truy cập ngay vào màn hình **Trợ lý y tế (AI-first)** kèm lối tắt đặt lịch khám và tra cứu chuyên khoa, để tôi có thể mô tả triệu chứng hoặc chuẩn bị đặt lịch ngay mà không bị ép đăng nhập.
- **US-02 (Điều hướng 4 khu vực cốt lõi):** Với vai trò là khách hoặc bệnh nhân, tôi muốn chuyển đổi mượt mà giữa 4 mục trên thanh điều hướng dưới cùng (`Trợ lý y tế`, `Lịch hẹn`, `Hồ sơ khám`, `Tài khoản`), để tôi định vị nhanh đúng chức năng mình cần mà không bị lạc hoặc mất trạng thái màn hình đang xem.
- **US-03 (Trải nghiệm giao diện phẳng, dễ đọc và trợ năng y tế):** Với vai trò là bệnh nhân (bao gồm người lớn tuổi hoặc người đang mệt), tôi muốn mọi màn hình có bố cục phẳng rõ ràng, cỡ chữ dễ đọc, nút bấm đủ lớn và không vỡ giao diện khi phóng to chữ hệ thống, để tôi thao tác chính xác mà không bị rối mắt.
- **US-04 (Kết nối dữ liệu thực & thông báo lỗi tiếng Việt chuẩn xác):** Với vai trò là người dùng ứng dụng di động, tôi muốn màn hình Trợ lý y tế tải danh mục chuyên khoa thực tế từ máy chủ phòng khám và hiển thị rõ các trạng thái đang tải, danh sách rỗng hoặc thông báo lỗi tiếng Việt thân thiện khi mất kết nối, để tôi luôn biết rõ tình trạng hoạt động và có thể bấm thử lại ngay.
- **US-05 (Quản lý phiên đăng nhập an toàn và đúng đối tượng Bệnh nhân):** Với vai trò là bệnh nhân đã có tài khoản trên hệ thống MediSchedule, tôi muốn mã phiên đăng nhập của mình được lưu trữ bảo mật trên thiết bị, tự động kiểm tra vai trò `PATIENT` và tự động đăng xuất sạch sẽ khi phiên hết hạn (`401`), để thông tin sức khỏe cá nhân của tôi được bảo vệ an toàn.
- **US-06 (Màn hình kiểm thử trực quan bộ thành phần giao diện):** Với vai trò là người kiểm định sản phẩm ở môi trường phát triển, tôi muốn có một màn hình trưng bày đầy đủ 8 thành phần giao diện dùng chung ở mọi trạng thái, để tôi đối chiếu tính đồng nhất trước khi phát triển các màn hình nghiệp vụ ở các lô tiếp theo.

## 3. Tiêu chí nghiệm thu (BDD)

- **AC-01 (Luồng chính — Mở ứng dụng ở chế độ Khách theo hướng AI-first):** Với điều kiện người dùng lần đầu mở ứng dụng và chưa đăng nhập, khi ứng dụng khởi động xong, thì hệ thống hiển thị ngay khung chính với thanh điều hướng 4 mục (`Trợ lý y tế`, `Lịch hẹn`, `Hồ sơ khám`, `Tài khoản`), mặc định chọn `Trợ lý y tế`, hiển thị lời chào, các gợi ý hỏi nhanh AI, nút hành động **"Đặt lịch khám ngay"** và khung nhập câu hỏi ở vùng ngón cái, không chuyển hướng cưỡng bức sang màn hình đăng nhập.
- **AC-02 (Luồng chính — Tải danh mục chuyên khoa thực từ Backend):** Với điều kiện máy chủ `backend` đang hoạt động và có chuyên khoa kích hoạt (`active = true`), khi người dùng mở mục `Trợ lý y tế` (khu vực chuyên khoa gợi ý), thì ứng dụng hiển thị hiệu ứng khung chờ phẳng (skeleton), sau đó gọi `GET /api/public/specialties` và hiển thị đúng danh sách tên các chuyên khoa đang hoạt động từ máy chủ.
- **AC-03 (Trường hợp biên — Danh mục chuyên khoa rỗng):** Với điều kiện máy chủ trả về danh sách chuyên khoa rỗng `[]`, khi khu vực chuyên khoa trên `Trợ lý y tế` tải xong, thì ứng dụng hiển thị khối trạng thái rỗng với thông báo tiếng Việt rõ ràng và nút tải lại thay vì để vùng trống.
- **AC-04 (Trường hợp biên — Mất kết nối hoặc lỗi máy chủ):** Với điều kiện máy chủ `backend` chưa bật hoặc thiết bị mất mạng, khi ứng dụng gọi `API` thất bại, thì ứng dụng hiển thị trạng thái lỗi kèm thông báo tiếng Việt từ phản hồi `{code, message}` của máy chủ (hoặc `"Không kết nối được máy chủ"` khi lỗi mạng) cùng nút **"Thử lại"** hoạt động được.
- **AC-05 (Luồng chính — Phân biệt Khách và Bệnh nhân ở các mục cá nhân):** Với điều kiện người dùng đang ở chế độ Khách (chưa có phiên đăng nhập), khi người dùng chuyển sang các mục cần tài khoản như `Lịch hẹn` hoặc `Hồ sơ khám`, thì màn hình hiển thị thẻ hướng dẫn thân thiện giải thích quyền lợi dành cho bệnh nhân kèm nút hành động dẫn tới thao tác đăng nhập (hoặc tra cứu đặt lịch cho khách), không làm văng ứng dụng hay báo lỗi hệ thống.
- **AC-06 (Luồng chính — Lưu trữ bảo mật và tự động thu hồi phiên hết hạn):** Với điều kiện thiết bị đang lưu mã `JWT` trong vùng lưu trữ an toàn của hệ điều hành, khi ứng dụng gọi `GET /api/auth/me` nhận mã `200` với `role = "PATIENT"`, thì ứng dụng ghi nhận trạng thái đã đăng nhập; ngược lại khi bất kỳ `API` nào trả về mã `401`, thì ứng dụng tự động xóa mã `JWT` khỏi bộ nhớ an toàn và đưa phiên về chế độ Khách mà không làm treo màn hình.
- **AC-07 (Trường hợp biên — Chặn tài khoản nhân viên dùng nhầm ứng dụng Bệnh nhân):** Với điều kiện một tài khoản có vai trò khác `PATIENT` (ví dụ `ADMIN`, `DOCTOR`, `RECEPTIONIST`, `PHARMACIST`, `SUPPORT`, `LAB_TECH`) được xác thực qua `API`, khi hệ thống kiểm tra thông tin tài khoản từ `/api/auth/me`, thì ứng dụng lập tức xóa mã phiên vừa nhận và hiển thị thông báo tiếng Việt: `"Ứng dụng di động này chỉ dành cho Khách và Bệnh nhân. Nhân viên phòng khám vui lòng sử dụng hệ thống trên trình duyệt Web."`.
- **AC-08 (Luồng chính — Quy chuẩn giao diện phẳng & trợ năng):** Với điều kiện người dùng xem bất kỳ màn hình nào trong Lô 1 (bao gồm màn hình trưng bày bộ thành phần giao diện), khi kiểm tra hiển thị và tăng tỷ lệ cỡ chữ hệ thống lên `130%` (`textScaler = 1.3`), thì toàn bộ nút bấm và ô chọn đều đạt chiều cao tối thiểu `48dp`, không có bất kỳ thành phần nào có bóng đổ (`elevation = 0`), chỉ dùng một màu nhấn `#0E7490` và không xảy ra lỗi tràn khung chữ (`overflow`).

## 4. Ảnh hưởng liên Capability

Bỏ qua mục này vì đây là `Full Pipeline` khởi tạo ứng dụng khách mới hoàn toàn trong thư mục `mobile/`, chỉ đọc/gọi `API` có sẵn và không sửa đổi bất kỳ dòng mã nào của `backend` hay `web`.

## 5. Giả định

- **GĐ-01 (Xử lý tài khoản nhân viên y tế):** Ứng dụng từ chối giữ phiên đăng nhập nếu `role != PATIENT` (áp dụng cho `AC-07`). Nếu sau này cần mở thêm phân hệ Bác sĩ trên cùng ứng dụng thì chỉ cần gỡ điều kiện chặn này và bổ sung nhánh điều hướng theo vai trò.
- **GĐ-02 (Cấu hình địa chỉ máy chủ Backend):** Địa chỉ `API` được truyền qua biến cấu hình lúc chạy (`--dart-define=API_BASE_URL=...`), mặc định tự nhận `http://10.0.2.2:8085/api` khi chạy trên máy ảo Android và `http://localhost:8085/api` trên iOS Simulator / Windows / Web dev để khớp ngay với cổng `8085` của `backend` hiện tại (áp dụng cho `AC-02`, `AC-04`). Nếu đổi cổng `backend` thì chỉ cần truyền lại `API_BASE_URL`, không phải sửa mã nguồn.
- **GĐ-03 (Phạm vi các mục trong Lô 1):** Ở Lô 1, thanh điều hướng 4 mục đã hoạt động hoàn chỉnh theo hướng **AI-first** (`Trợ lý y tế` làm Tab 1 mặc định), kết nối dữ liệu chuyên khoa thật từ `backend` (`GET /api/public/specialties`) và có lối mở màn hình kiểm thử bộ 8 thành phần giao diện (chỉ hiện ở bản debug); biểu mẫu Đăng nhập/Đăng ký đầy đủ, kết nối luồng chat SSE AI/CSKH thời gian thực, Wizard Đặt lịch 3 bước, Lịch hẹn và Bệnh án sẽ được triển khai tuần tự ở các lô tiếp theo.


## 6. Kết quả Kiểm thử & Nghiệm thu QA (Lô 1)

- **Phân tích tĩnh (`flutter analyze`):** `0` lỗi, `0` cảnh báo (`No issues found!`).
- **Unit & Widget Test (`flutter test`):** `9/9` test cases **PASSED** (`100%`).
- **Kiểm thử thực tế Backend (`:8085`) & Google Chrome (`:5175`):** Đã kiểm chứng toàn bộ các mã phản hồi `200`, `201`, `400`, `401`, `403`, `409`, dọn sạch `100%` dữ liệu QA tạm trong PostgreSQL (`0` bản ghi còn sót) và mở ứng dụng Flutter AI-first trực tiếp trên trình duyệt Google Chrome.

| Mã AC | Hạng mục kiểm thử | Kết quả |
|---|---|---|
| `AC-01` | Mở ứng dụng chế độ Khách vào thẳng khung 4 Tab AI-first (`Trợ lý y tế` mặc định) | **PASS** |
| `AC-02` | Hiện `MsSkeleton` và tải đúng 10 chuyên khoa đang hoạt động từ `GET /api/public/specialties` | **PASS** |
| `AC-03` | Trạng thái danh mục chuyên khoa rỗng + nút `Tải lại` | **PASS** |
| `AC-04` | Chuẩn hóa lỗi `{code, message, fields}` tiếng Việt của Backend & lỗi mạng + nút `Thử lại` | **PASS** |
| `AC-05` | Thẻ hướng dẫn thân thiện cho Khách ở Tab `Lịch hẹn` & `Hồ sơ khám` | **PASS** |
| `AC-06` | Lưu trữ bảo mật `JWT` cho `PATIENT` & tự động thu hồi phiên khi gặp `401` | **PASS** |
| `AC-07` | Chặn tài khoản nhân viên (`role != PATIENT`) đăng nhập nhầm & xóa sạch token | **PASS** |
| `AC-08` | Giao diện phẳng (`elevation = 0`), màu nhấn `#0E7490`, nút `>= 48dp`, không tràn chữ ở `130%` trên cả `UI Kit Showcase` | **PASS** |
