# UX/UI SPECIFICATION: Lô 2 — Đăng ký/Hồ sơ, Đặt lịch 3 Bước, Lịch hẹn, Mã QR Check-in & Thông báo Nhắc hẹn

## 1. Kiến trúc Điều hướng & Luồng Màn hình Lô 2

Giữ nguyên cấu trúc **Bottom Navigation 4 Tab** (`Trợ lý y tế`, `Lịch hẹn`, `Hồ sơ khám`, `Tài khoản`) của Lô 1 và mở rộng các màn hình nghiệp vụ toàn trang (ẩn thanh đáy ở các luồng tập trung như Wizard Đặt lịch, Đăng ký, Đổi lịch để tối ưu không gian bàn phím & nút hành động dính đáy):

1. **Từ Tab 1 (`Trợ lý y tế`):**
   - Nút **"Đặt lịch khám ngay"** → Mở `/booking` (**Wizard Đặt lịch 3 bước**).
   - Nút **"Xem tất cả"** chuyên khoa → Mở `/doctors` (**Danh mục Chuyên khoa & Đội ngũ Bác sĩ**).
   - Nút trên thẻ gợi ý chuyên khoa trong `AssistantChatScreen` → Mở `/booking?specialtyId=...`.
   - Biểu tượng **Chuông thông báo** trên `AppBar` (hiện khi đã đăng nhập `PATIENT`, kèm chấm số đỏ `unreadCount`) → Mở `/notifications` (**Trung tâm Thông báo**).
   - **Thẻ nổi Ngày đi khám** (chỉ hiện khi hôm nay có lịch `BOOKED` / `CHECKED_IN`): Nền `#ECFEFF`, viền `#0E7490` `1dp`, hiển thị Buổi/Giờ, Phòng khám, Số thứ tự (`queueNumber`) và nút 1 chạm **"Mã QR Check-in"**.
2. **Tại Tab 2 (`Lịch hẹn`):**
   - **Chế độ Khách (`Guest`):** Thẻ chào mừng phẳng + nút chính **"Đặt lịch nhanh không cần tài khoản"** (`/booking`) + nút phụ **"Đăng nhập quản lý lịch hẹn"** (`/login`). Nếu Khách vừa đặt lịch trong phiên trên máy này, hiển thị thêm thẻ **"Phiếu hẹn vừa đặt trên thiết bị này"** kèm nút mở lại **Mã QR Check-in**.
   - **Chế độ Bệnh nhân (`PATIENT`):**
     - Nút `+ Đặt lịch` trên `AppBar` + Chuông thông báo.
     - Dải `MsSelectChip` cuộn ngang lọc theo `people` (`Tất cả`, `Bản thân`, tên từng người thân đã đặt hộ).
     - Thanh chuyển phân đoạn phẳng (**Sắp tới** | **Lịch sử & Đã hủy**).
     - Mỗi thẻ lịch hẹn (`MsFlatCard`) hiển thị: `MsStatusBadge` (Icon + Nhãn tiếng Việt), Mã lịch `bookingCode`, Tên người khám (kèm nhãn `"Đặt hộ"` nếu `forSelf == false`), Ngày & Buổi/Giờ khám, Bác sĩ & Chuyên khoa, Phòng khám & **Số thứ tự nổi bật** (nếu đã có), cùng dải nút thao tác: **"Mã QR Check-in"**, **"Đổi lịch (còn x/2)"**, **"Hủy lịch"**.
3. **Tại Tab 4 (`Tài khoản`):**
   - **Chưa đăng nhập:** Nút mở `/login` và nút mở thẳng `/register` (**Đăng ký tài khoản Bệnh nhân**).
   - **Đã đăng nhập `PATIENT`:** Thẻ tài khoản + mục **"Hồ sơ bệnh nhân của tôi"** (`/account/profile` — cập nhật thông tin hành chính, thẻ BHYT, dị ứng) + mục **"Cài đặt nhắc giờ hẹn trên thiết bị"** (bật/tắt nhắc trước `24h` & `2h`) + nút **Đăng xuất**.

## 2. Thiết kế Chi tiết Các Màn hình Trọng tâm (Chuẩn Phẳng `MsTheme`)

### 2.1. Wizard Đặt lịch khám 3 Bước (`/booking`)
- **Thanh tiến trình 3 bước phẳng ở đầu trang:** `1. Lịch & Bác sĩ` → `2. Người khám` → `3. Xác nhận` (dùng thanh ngang `#0E7490` trên nền `#E9F6F9`, không đổ bóng).
- **Bước 1 — Chọn Thời gian & Chuyên môn:**
  - **Thanh ngày cuộn ngang (`DateStrip` 14 ngày):** Mỗi ô ngày `>= 56x68 dp`, nền trắng viền `#D5E7EC`; ngày đang chọn nền `#0E7490` chữ trắng; kèm nút `"Chọn ngày khác"` mở hộp lịch phẳng.
  - **Chọn Buổi khám (`BookingShift`):** Lưới chip `MsSelectChip` (`Sáng 07:00–11:30`, `Chiều 13:00–17:00`...).
  - **Chọn Chuyên khoa (Không bắt buộc):** Bộ chọn Bottom Sheet phẳng có ô tìm nhanh + tùy chọn `"Chưa chọn chuyên khoa (để phòng khám tư vấn)"`.
  - **Chọn Bác sĩ trực ca:** Danh sách thẻ bác sĩ đang trực trong `ngày + buổi` đó, kèm tùy chọn đầu tiên `"Phòng khám sắp xếp bác sĩ"`. Khi chọn đích danh bác sĩ có phụ phí chỉ định (`fee > 0`), hiển thị dải thông báo phẳng nền `#ECFEFF` viền `#D5E7EC`: *"Phụ phí chỉ định bác sĩ chuyên khoa: xx.xxx đ"*.
- **Bước 2 — Người khám & Triệu chứng:**
  - Nếu đã đăng nhập `PATIENT`: 2 chip lớn `>= 48dp` (**"Khám cho bản thân"** | **"Đặt hộ người thân"**). Chọn *"Bản thân"* hiển thị thẻ chỉ đọc Họ tên & SĐT tài khoản. Chọn *"Đặt hộ"* mở ô nhập Họ tên người khám (bắt buộc) & SĐT người khám (tùy chọn — ghi chú rõ *"Để trống sẽ dùng SĐT tài khoản của bạn"*).
  - Nếu là `Guest`: Hiển thị bắt buộc `MsTextField` Họ và tên + Số điện thoại.
  - Ô nhập **Triệu chứng / Lý do khám** (`maxLength: 500`, 3 dòng) + các chip gợi ý điền nhanh.
- **Bước 3 — Kiểm tra & Chốt lịch:**
  - Một `MsFlatCard` duy nhất trình bày bảng cặp `Nhãn — Giá trị` rõ ràng (Người khám, SĐT liên hệ, Ngày & Buổi khám, Chuyên khoa, Bác sĩ, Phụ phí chỉ định nếu có, Triệu chứng).
  - Nút dính đáy (`SafeArea`): **"Xác nhận đặt lịch"** (`MsButton.primary`, `minHeight: 48dp`, khóa bấm lặp `isLoading`).

### 2.2. Thẻ Phiếu hẹn & Mã QR Check-in (`QrPassSheet`)
- Mở tự động sau khi đặt lịch thành công hoặc mở bằng Bottom Sheet phẳng (`borderRadius: 16dp`, nền trắng, viền đỉnh `#D5E7EC`) từ thẻ lịch hẹn:
  - Khung QR vuông nền trắng viền `#D5E7EC` đặt chính giữa, kích thước `200x200 dp` (độ tương phản đen/xanh đậm `#0F2A33` tuyệt đối trên nền `#FFFFFF` để máy quét quang học tại quầy đọc nhạy 100%).
  - Mã đặt lịch in đậm cỡ lớn (`20sp SemiBold`, ví dụ `MS-261227-XXXX`) kèm nút **"Sao chép mã"** (`>= 48dp`).
  - Trạng thái nhắc hẹn: Dòng thông báo phẳng *"Đã bật nhắc lịch trước 24 giờ và 2 giờ khám"* kèm công tắc bật/tắt nhanh.
  - Hướng dẫn 1 dòng ngắn gọn: *"Đưa mã QR hoặc đọc mã lịch này tại quầy lễ tân khi đến phòng khám."*

### 2.3. Hộp thoại Đổi lịch (`RescheduleScreen` / Sheet) & Hủy lịch (`CancelSheet`)
- **Đổi lịch:** Đầu màn hình đóng khung thẻ `"Lịch hiện tại"` (nền `#F4FAFC`, viền `#D5E7EC`) kèm nhãn `"Lượt đổi còn lại: x/2"`. Khóa cặp `ngày + buổi` trùng với lịch hiện tại. Nếu bác sĩ cũ không trực ở ngày/buổi mới: hiển thị thẻ cảnh báo màu `warning` (`#FEF3C7` / viền `#D97706` / chữ `#92400E` kèm icon cảnh báo) và **vô hiệu hóa nút `"Xác nhận đổi"`** cho đến khi bệnh nhân chọn bác sĩ khác hoặc chọn `"Phòng khám sắp xếp"`.
- **Hủy lịch:** Hiển thị hạn hủy (`cancelBeforeHours` giờ trước buổi khám), các chip chọn nhanh lý do phổ biến (*"Bận việc đột xuất"*, *"Đã khỏi triệu chứng"*, *"Muốn đặt lại ngày khác"*) điền vào `MsTextField` lý do + nút `MsButton.danger` **"Xác nhận hủy lịch"**.

## 3. Đảm bảo 6 Trạng thái Giao diện & Trợ năng Y tế

| Trạng thái | Quy chuẩn hiển thị trên toàn bộ màn hình Lô 2 |
|---|---|
| `Loading` | Dùng `MsSkeleton` cho danh sách bác sĩ, ca khám, lịch hẹn, thông báo và hồ sơ; không dùng vòng xoay chặn cứng toàn trang khi tải danh sách |
| `Empty` | `MsStateView.empty` tiếng Việt tự nhiên kèm nút CTA cụ thể (ví dụ: chưa có lịch hẹn → nút *"Đặt lịch khám ngay"*; chưa có thông báo → *"Bạn chưa có thông báo mới"*) |
| `Default / Success` | Nền `#FFFFFF`, viền `1dp` `#D5E7EC`, `elevation: 0`, phản hồi thành công bằng `SnackBar` phẳng hoặc màn hình Phiếu hẹn QR |
| `Partial` | Khi `GET /api/patient/profiles/me` trả `204` (chưa tạo hồ sơ) hoặc chuyên khoa tải lỗi trong Wizard Đặt lịch: vẫn cho phép người dùng điền tạo mới hồ sơ / vẫn cho phép đặt lịch theo ngày + buổi mà không chặn toàn bộ biểu mẫu (khớp `BookingWidget.tsx`) |
| `Error` | Hiển thị nguyên văn `message` và `fields` tiếng Việt từ `MsApiError`; giữ nguyên dữ liệu biểu mẫu khi gửi `POST`/`PUT` thất bại |
| `Disabled / Scale 1.3x` | Mọi vùng chạm `>= 48x48 dp`; không khóa cứng `height` của thẻ chứa văn bản để khi `textScaler = 1.3` trên màn hình `360dp` các dòng tự xuống hàng mượt, `0` lỗi tràn khung |

## 4. Anti-slop Check

- [x] Không dùng bất kỳ `box-shadow` hay `elevation > 0` nào; không có `surfaceTintColor` của Material 3.
- [x] Chỉ sử dụng duy nhất 1 màu nhấn thương hiệu `#0E7490` và các token trạng thái chuẩn từ `MsPalette`.
- [x] Không bịa đặt số sao đánh giá bác sĩ, số lượt khám giả hay thông tin giá khám ngoài dữ liệu `API` thực tế (`/api/public/designation-fees`).
- [x] Mọi nhãn trạng thái lịch hẹn (`Đã đặt`, `Đã tiếp đón`, `Đang khám`, `Hoàn tất`, `Đã hủy`, `Vắng mặt`) đều đi kèm biểu tượng ngữ nghĩa + chữ tiếng Việt rõ ràng.
