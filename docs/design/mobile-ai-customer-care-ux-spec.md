# UX/UI SPECIFICATION: Lô 3 — Login-First, Màn hình Home AI-First Cá nhân hóa & Trung tâm Chăm sóc Khách hàng

## 1. Luồng Điều hướng Mới (`Login-First` & `AI + Customer Care Hub`)

```mermaid
flowchart LR
    Boot["Khởi động App"] --> Guard{"Đã có phiên\nPATIENT?"}
    Guard -- "Chưa / 401" --> Login["/login (Splash -> Sheet)\n& /register"]
    Guard -- "Đã đăng nhập" --> Tab1["Tab 1: Trợ lý & CSKH\n(AI-First Care Home)"]

    Tab1 --> AiChat["/ai-chat\nChat Trợ lý AI (SSE + Hồ sơ + Ảnh)"]
    Tab1 --> SupportChat["/support-chat\nChat Nhân viên CSKH (SSE trực tiếp)"]
    Tab1 --> Review["Bottom Sheet Đánh giá sau khám\n(1-5 sao Bác sĩ & Dịch vụ)"]
    AiChat -- "Cần người thật hỗ trợ" --> SupportChat
    Review -- "Điểm <= 3 sao" --> SupportChat
```

- **Cổng `Login-First`:**
  - Khi `authSession.status == checking`: hiển thị màn chờ thương hiệu phẳng gọn nhẹ (không nháy vào Home rồi mới đá ra `/login`).
  - Khi `authSession.status == guest`: chỉ cho phép truy cập `/login`, `/register` (và `/showcase` khi debug); mọi route khác tự `redirect` về `/login`.
  - Khi đăng nhập thành công: tự vào `/assistant` (Tab 1: **Trợ lý & CSKH**).

---

## 2. Thiết kế Màn hình Tab 1 Mới: `Trợ lý & CSKH` (Đã gỡ bỏ Chuyên khoa & Mô tả triệu chứng tĩnh)

Màn hình Home được dọn sạch hoàn toàn các khối danh mục truyền thống để trở thành **Trợ lý Sức khỏe & Chăm sóc Khách hàng Cá nhân**:

1. **Thanh tiêu đề (`AppBar` phẳng, `elevation: 0`):**
   - Logo + `MediSchedule` bên trái; bên phải gồm nút nhanh **CSKH** (kèm chấm số đỏ `customerUnread` nếu nhân viên vừa nhắn) và **Chuông thông báo** (`MsNotificationBell`).
2. **Thẻ nổi Ưu tiên trong ngày (chỉ hiện khi có sự kiện thực tế):**
   - Nếu hôm nay có lịch khám (`BOOKED` / `CHECKED_IN`): ghim `TodayAppointmentBanner` (Phòng, `STT`, nút mở **Mã QR Check-in**).
3. **Khối Trung tâm — Thẻ Trợ lý AI Hỏi thăm Cá nhân hóa (`Proactive AI Care Card`):**
   - Nền chuyển sắc phẳng dịu (`#ECFEFF` → `#E9F6F9`), viền `1dp` `#D5E7EC`, không bóng đổ.
   - **Lời mở đầu động theo Hồ sơ bệnh nhân:**
     - *Trường hợp 1 (Có đơn thuốc đang uống / vừa khám):*
       - Nhãn: `Đồng hành sau điều trị`
       - Tiêu đề: `"Xin chào, [Tên bệnh nhân]"`
       - Lời hỏi thăm của AI: *"Gần đây bạn đã khám **[Chẩn đoán]** và dùng thuốc **[Tên thuốc]**. Hôm nay bạn cảm thấy cơ thể thế nào rồi?"*
       - Các chip phản hồi 1 chạm (`>= 48dp`, bấm vào mở thẳng `/ai-chat` gửi kèm ngữ cảnh hồ sơ):
         1. `"Tôi thấy đỡ nhiều rồi, cần lưu ý gì tiếp theo?"`
         2. `"Triệu chứng vẫn còn hoặc tôi thấy hơi khó chịu sau khi uống thuốc"`
         3. `"Nhắc giúp tôi cách dùng thuốc và lịch tái khám"`
     - *Trường hợp 2 (Có xét nghiệm bất thường `HIGH`/`LOW` nhưng không còn đơn thuốc đang uống):*
       - AI gợi ý: *"Bạn có kết quả xét nghiệm **[Tên dịch vụ]** gần đây cần lưu ý. Bạn có muốn trợ lý giải thích ý nghĩa chỉ số này và gợi ý hướng theo dõi không?"*
     - *Trường hợp 3 (Bệnh nhân mới chưa có bệnh án):*
       - AI chào mừng: *"Tôi là Trợ lý AI riêng của bạn tại MediSchedule. Hãy hỏi tôi bất cứ điều gì về sức khỏe, lịch bác sĩ trực hoặc nhờ tôi đặt lịch giúp bạn."*
4. **Khối Chăm sóc Khách hàng & Hậu khám (`Customer Care Section`):**
   - **Thẻ 1 — Chat trực tiếp với Nhân viên CSKH (`/support-chat`):**
     - Hiển thị trạng thái hội thoại hiện tại (*"Đội ngũ CSKH sẵn sàng hỗ trợ BHYT, viện phí, đổi lịch"* hoặc trích đoạn tin nhắn mới nhất của nhân viên kèm badge đỏ `x tin mới`).
     - Nút chạm rõ ràng `>= 48dp`: **"Nhắn tin với Nhân viên CSKH"**.
   - **Thẻ 2 — Chăm sóc sau lượt khám (`Visit Review Prompt`, hiện khi có lượt khám `DONE` trong 30 ngày chưa đánh giá):**
     - *"Phòng khám rất mong lắng nghe cảm nhận của bạn sau buổi khám với **[Tên Bác sĩ]** ngày **[DD/MM]**."* → Nút **"Đánh giá chất lượng khám"**.
   - **Thẻ 3 — Lối tắt Đặt lịch thủ công & Tổng đài Hỗ trợ:**
     - Hai nút phẳng cân đối: **"Đặt lịch khám"** (`/booking`) & thông tin **Hotline / Giờ làm việc** (`1900 6868` từ `homepage.intro`).
5. **Thanh Nhập Chat AI Dính Đáy (`Sticky AI Composer`):**
   - Nút đính kèm ảnh da (`Icons.add_photo_alternate_outlined`) + Ô nhập *"Nhắn cho Trợ lý AI của bạn..."* + Nút gửi tròn `#0E7490` (`48×48 dp`).

---

## 3. Thiết kế Khung Chat Trợ lý AI Thực tế (`/ai-chat`)

- **Thanh trạng thái Ngữ cảnh Hồ sơ (`Patient Context Bar`):**
  - Dải mảnh nền `#F4FAFC`, viền đáy `#D5E7EC`, hiển thị rõ: *"Đang cá nhân hóa theo hồ sơ bệnh án của bạn"* kèm nút công tắc / liên kết **"Tắt dùng hồ sơ"** (minh bạch quyền riêng tư y tế).
- **Luồng Tin nhắn (`CustomScrollView` / `ListView`):**
  - Bong bóng bệnh nhân màu `#0E7490` chữ trắng (hỗ trợ hiển thị ảnh đính kèm bo góc `12dp`).
  - Bong bóng AI nền `#FFFFFF` viền `#D5E7EC`:
    - Khi đang nhận `SSE delta`: chữ hiện mượt theo luồng kèm chỉ báo *"Đang phân tích..."* và nút **"Dừng"**.
    - Khi `emergency == true`: Thẻ cảnh báo viền đỏ `#DC2626`, nền `#FEF2F2` nhắc gọi ngay **115** hoặc đến cơ sở cấp cứu gần nhất.
    - Khi có `doctors` (`SuggestedDoctor[]`): Danh sách thẻ bác sĩ đang trực (ghi chú *"Đã từng khám cho bạn"* nếu `lastVisit != null`).
    - Khi có `booking` (`BookingDraft`): Thẻ **"Phiếu đặt lịch đề xuất"** (Ngày, Buổi, Giờ trống chọn nhanh từ `freeTimes`, Chuyên khoa, Bác sĩ, Phụ phí chỉ định) + nút **"Xác nhận đặt lịch ngay"** (`POST /api/bookings` → hiện ngay Mã lịch & nút mở Mã QR Check-in).
    - Chân câu trả lời AI luôn có lối tắt nhẹ: *"Cần nhân viên hỗ trợ thủ tục? Chat CSKH ›"* và dòng lưu ý *"Gợi ý AI chỉ mang tính tham khảo, không thay thế chẩn đoán của bác sĩ."*

---

## 4. Thiết kế Khung Chat Nhân viên CSKH (`/support-chat`) & Đánh giá Sau khám

- **Màn hình Chat CSKH (`/support-chat`):**
  - Header hiển thị **"Chăm sóc khách hàng trực tuyến"** kèm trạng thái hội thoại (`Đang kết nối trực tuyến`, hoặc tên trạng thái `Mới` / `Đang tiếp nhận`).
  - Dải chip hỏi nhanh CSKH khi mở đầu: *"Hỏi thủ tục thẻ BHYT"*, *"Hỗ trợ đổi/dời lịch khám"*, *"Thắc mắc chi phí & hóa đơn"*, *"Phản ánh sau khi uống thuốc"*.
  - Tự động nhận tin nhắn mới của nhân viên qua `SSE /api/public/support/stream` và tự đánh dấu đã đọc (`POST /api/public/support/read`).
- **Bottom Sheet Đánh giá Lượt khám (`VisitReviewSheet`):**
  - Hai hàng chọn sao phẳng kích thước lớn (`48×48 dp` mỗi ngôi sao, dễ chạm cho người lớn tuổi):
    1. **Chất lượng Bác sĩ khám** (`1` → `5` sao + nhãn mô tả *Rất chưa hài lòng* → *Rất hài lòng*).
    2. **Dịch vụ tiếp đón & Phòng khám** (`1` → `5` sao).
  - Ô nhập nhận xét góp ý (`maxLength: 1000`).
  - Sau khi gửi thành công: nếu `doctorScore <= 3 || serviceScore <= 3`, hiển thị ngay hộp chăm sóc: *"Cảm ơn bạn đã góp ý thẳng thắn. Bộ phận CSKH rất mong được hỗ trợ trực tiếp để khắc phục trải nghiệm của bạn."* kèm nút **"Mở Chat với Nhân viên CSKH"**.

---

## 5. Đảm bảo 6 Trạng thái UI & Anti-slop Check

- [x] **Đủ 6 trạng thái:** `Loading` (`MsSkeleton` cho thẻ hỏi thăm hồ sơ & lịch sử chat CSKH), `Empty`, `Streaming/Partial` (chữ AI chạy dần qua SSE), `Success`, `Error` (khi Ollama tắt `503` hiện thẻ lỗi tiếng Việt + nút chuyển ngay sang Chat CSKH), `Disabled` (khóa gửi đúp).
- [x] **Phẳng tuyệt đối (`elevation: 0`):** Không bóng đổ, không `surfaceTintColor`, duy nhất 1 màu nhấn `#0E7490`, viền `#D5E7EC`.
- [x] **Trợ năng y tế:** Mọi nút, chip gợi ý, ngôi sao đánh giá đều `>= 48dp`; tương thích `textScaler = 1.3` trên màn hình `360dp` không tràn chữ.
