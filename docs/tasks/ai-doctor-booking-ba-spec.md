# BA SPEC: Trợ lý AI — bác sĩ trực, gợi ý bác sĩ và đặt lịch qua chat

- **Trạng thái:** Đã phê duyệt (2026-12-13)
- **Độ phức tạp:** Trung bình
- **Domain:** Trợ lý AI trang chủ (mở rộng `docs/tasks/ai-chat-ba-spec.md`, AC-01…AC-15 giữ nguyên)

## 1. Tổng quan & Mục tiêu

Trợ lý AI hiện chỉ gợi ý chuyên khoa rồi đẩy khách sang form đặt lịch. Task này để AI dùng dữ liệu thật của phòng khám
(lịch trực bác sĩ, lịch sử khám của bệnh nhân đăng nhập) để: trả lời ai trực lúc nào, đề xuất bác sĩ cụ thể kèm ca trực
gần nhất, và đặt lịch ngay trong khung chat — giảm số bước từ "hỏi triệu chứng" đến "có lịch khám".

"Huấn luyện" ở đây nghĩa là cung cấp dữ liệu lịch trực / lịch sử khám và hướng dẫn trả lời cho model mỗi lần hỏi, không
fine-tune model.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là khách xem trang chủ, tôi muốn hỏi "sáng mai có bác sĩ nào trực không", để biết có thể tới
  khám lúc đó không.
- **US-02:** Với vai trò là khách mô tả triệu chứng hoặc gửi ảnh, tôi muốn được đề xuất bác sĩ cụ thể thuộc khoa phù hợp
  và ca trực gần nhất của họ, để chọn được lịch khám ngay.
- **US-03:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn được ưu tiên đề xuất bác sĩ đã từng khám cho tôi (đúng khoa),
  để tiếp tục khám với người đã hiểu bệnh sử của mình.
- **US-04:** Với vai trò là khách hoặc bệnh nhân, tôi muốn đặt lịch ngay trong khung chat sau khi được tư vấn, để không
  phải điền lại form đặt lịch.

## 3. Tiêu chí nghiệm thu (BDD)

Quy ước: "cửa sổ đặt lịch" = hôm nay tới hôm nay + 6 ngày theo giờ phòng khám (Asia/Ho_Chi_Minh), trùng form trang chủ.
"Ca trực" = bác sĩ đang hoạt động được phân vào một ca đang bật của một ngày (màn Lịch làm việc của admin).

### Tra bác sĩ trực (US-01)

- **AC-16 (Luồng chính):** Với điều kiện có bác sĩ được phân ca trong cửa sổ đặt lịch, khi khách hỏi bác sĩ trực theo
  một thời điểm ("sáng mai", "chiều thứ 7", "8 giờ ngày 15", "bây giờ"), thì AI quy thời điểm đó về ngày + ca chứa giờ
  đó và liệt kê bác sĩ trực ca đó kèm chuyên khoa; khách nêu thêm khoa thì chỉ liệt kê bác sĩ khoa đó.
- **AC-17 (Trường hợp biên):** Với điều kiện ca đó không có bác sĩ trực (hoặc không có khoa khách hỏi), khi khách hỏi,
  thì AI nói rõ không có và đề xuất ca gần nhất sau đó có bác sĩ (đúng khoa nếu khách nêu khoa), không bịa tên.
- **AC-18 (Trường hợp biên):** Với điều kiện thời điểm khách hỏi ngoài cửa sổ đặt lịch, đã qua, hoặc ngoài giờ mọi ca,
  khi khách hỏi, thì AI nói chưa có lịch / ngoài giờ khám, nêu các ca trong ngày và mời gọi hotline với ngày xa hơn.
- **AC-19 (Luồng chính):** Với điều kiện admin vừa sửa lịch làm việc, khi khách hỏi, thì AI trả lời theo lịch mới (đọc
  dữ liệu mỗi lần hỏi, như AC-09).

### Đề xuất bác sĩ theo triệu chứng / ảnh (US-02)

- **AC-20 (Luồng chính):** Với điều kiện AI gợi ý được một chuyên khoa (bằng chữ hoặc ảnh, theo AC-10/AC-13), khi trả
  lời, thì câu trả lời kèm tối đa 3 bác sĩ của khoa đó có ca trực trong cửa sổ đặt lịch, mỗi bác sĩ một ca gần nhất
  (ngày + tên ca + giờ), xếp theo ca gần nhất trước. Ca của hôm nay đã kết thúc không tính.
- **AC-21 (Trường hợp biên):** Với điều kiện khoa gợi ý không có bác sĩ nào trực trong cửa sổ đặt lịch, khi trả lời,
  thì AI nói hiện chưa có lịch bác sĩ khoa đó trong 7 ngày tới, vẫn mời đặt lịch theo khoa (phòng khám xếp bác sĩ sau)
  hoặc gọi hotline.
- **AC-22 (Trường hợp biên):** Với điều kiện khách có dấu hiệu cấp cứu (AC-05) hoặc AI hỏi lại vì triệu chứng mơ hồ, khi
  trả lời, thì không đề xuất bác sĩ và không mời đặt lịch.
- **AC-23:** Với điều kiện có bác sĩ đề xuất, khi câu trả lời hiện xong, thì dưới câu trả lời có danh sách bác sĩ đề
  xuất (tên, khoa, ca gần nhất) bấm chọn được — đây là dữ liệu hệ thống tính, không phụ thuộc chữ model viết.

### Ưu tiên bác sĩ từng khám (US-03)

- **AC-24 (Luồng chính):** Với điều kiện người chat đăng nhập vai trò Bệnh nhân và hồ sơ chính của tài khoản có lượt
  khám trạng thái Đã khám với bác sĩ thuộc khoa AI gợi ý, khi AI đề xuất bác sĩ, thì các bác sĩ đó đứng đầu danh sách,
  ghi "đã khám cho bạn ngày dd/MM/yyyy" (lần gần nhất), rồi mới tới bác sĩ khác; tổng vẫn tối đa 3.
- **AC-25 (Trường hợp biên):** Với điều kiện bác sĩ từng khám nhưng không có ca trực trong cửa sổ đặt lịch (hoặc đã
  ngừng hoạt động / chuyển khoa khác), khi đề xuất, thì vẫn nêu "bác sĩ X đã khám cho bạn hiện chưa có lịch trực 7 ngày
  tới" (trừ bác sĩ ngừng hoạt động: bỏ qua) nhưng không đưa vào danh sách chọn để đặt.
- **AC-26 (Bảo mật):** Với mọi người chat, khi AI dùng lịch sử khám, thì chỉ dùng tên bác sĩ + ngày khám gần nhất; không
  đưa chẩn đoán, đơn thuốc, kết quả hay hồ sơ người thân vào prompt hay câu trả lời. Khách vãng lai và tài khoản vai trò
  khác Bệnh nhân không có phần này.

### Đặt lịch qua chat (US-04)

- **AC-27 (Luồng chính):** Với điều kiện câu trả lời có gợi ý khoa (và không cấp cứu), khi trả lời xong, thì câu cuối
  hỏi khách có muốn đặt lịch không và muốn khám khoảng thời gian nào.
- **AC-28 (Luồng chính):** Với điều kiện khách đồng ý và nêu thời gian (bằng chữ, hoặc bấm một bác sĩ / ca ở AC-23),
  khi tiếp tục, thì AI chốt ngày + ca trong cửa sổ đặt lịch, hỏi khách có muốn chỉ định bác sĩ không (nêu phí chỉ định
  của khoa nếu có, theo AC-09); khách vãng lai thì hỏi thêm họ tên và số điện thoại.
- **AC-29 (Luồng chính):** Với điều kiện đã đủ ngày, ca, khoa (và bác sĩ nếu chỉ định; họ tên + SĐT nếu là khách vãng
  lai), khi AI chốt, thì khung chat hiện thẻ xác nhận gồm ngày, ca + giờ, khoa, bác sĩ (hoặc "phòng khám xếp"), phí chỉ
  định nếu có, họ tên, SĐT, triệu chứng tóm tắt; có nút "Xác nhận đặt lịch" và "Sửa". Chưa bấm xác nhận thì không tạo
  lịch.
- **AC-30 (Luồng chính):** Với điều kiện khách bấm "Xác nhận đặt lịch", khi gửi, thì hệ thống tạo lịch y như form trang
  chủ (khách vãng lai: theo họ tên + SĐT; Bệnh nhân: cho chính mình, họ tên + SĐT lấy từ tài khoản), cùng mọi kiểm tra
  (cửa sổ ngày, ca đã kết thúc, bác sĩ có trực ca đó, giới hạn tần suất, trùng lịch), và chat hiện mã lịch + thông tin
  như màn kết quả đặt lịch trang chủ.
- **AC-31 (Trường hợp biên):** Với điều kiện tạo lịch bị từ chối (ca hết chỗ, bác sĩ không còn trực, SĐT sai định dạng,
  quá giới hạn…), khi gửi, thì chat hiện đúng thông báo lỗi của hệ thống và cho khách sửa / chọn ca khác, không mất
  hội thoại.
- **AC-32 (Trường hợp biên):** Với điều kiện khách nói thời gian mơ hồ ("tuần sau", "lúc nào rảnh"), khi chốt, thì AI
  đề xuất 2–3 ca cụ thể gần nhất có bác sĩ khoa đó để khách chọn, không tự chọn thay.
- **AC-33 (Trường hợp biên):** Với điều kiện khách từ chối đặt lịch, khi trả lời, thì AI không hỏi lại chuyện đặt lịch
  trong các câu tiếp theo trừ khi khách nhắc.
- **AC-34:** Nút "Đặt lịch khám" hiện có (cuộn tới form trang chủ, AC-04) vẫn giữ cho ai muốn tự điền form.
- **AC-35 (Không lưu):** Họ tên / SĐT khách nhập trong chat chỉ dùng để tạo lịch; hội thoại vẫn không lưu DB (AC-08).

### Hiển thị câu trả lời (bổ sung 14/12 theo yêu cầu user)

- **AC-36:** Với điều kiện AI đang sinh câu trả lời, khi chữ về dần, thì khung chat chỉ hiện thêm từng câu đã trọn
  (không hiện nửa câu / từng cụm từ); số, giờ, ngày, tiền ("07:30", "14/12", "100.000đ") không bị cắt giữa chừng; xong
  thì hiện đủ câu trả lời.
- **AC-37:** Với điều kiện câu trả lời có nhiều ý, khi hiện, thì chia 2–3 đoạn ngắn cách nhau một dòng trống (không
  markdown, không gạch đầu dòng), không có dòng trống thừa.

## 4. Ảnh hưởng liên Capability

- **Capability đang sửa:** trợ lý AI (`ai`).
- **Có thể bị ảnh hưởng:** `booking` (tạo lịch từ chat dùng chung luồng đặt lịch trang chủ — không đổi quy tắc, chỉ thêm
  nơi gọi); `schedule` (đọc lịch phân ca); `auth` (endpoint AI public nay cần biết người đăng nhập nếu có).
- **Blast radius code-level:** `AiChatService.prepare/systemPrompt/clinicInfo/finish`, `AiChatDtos.ChatReply` (web
  `AiChatWidget.tsx` đọc), `AiChatController` (`/api/public/ai/chat`, `/chat/stream`; `scripts/ai_eval.py` gọi
  `/chat`); `WorkScheduleService` (đọc phân ca); `AppointmentService.createByGuest/createByPatient` qua
  `POST /api/public/bookings`, `POST /api/bookings` (không sửa).
- **Hồi quy cho QA:** form đặt lịch trang chủ (khách + bệnh nhân, có/không chỉ định bác sĩ); AI chat AC-03…AC-15 (cấp
  cứu, ảnh, stream, rate limit); bộ đo `scripts/ai_eval.py` không tụt điểm.

## 5. Giả định

- **GĐ-01:** "Bây giờ" = ca đang diễn ra theo giờ phòng khám; giờ nằm giữa hai ca thì lấy ca kế tiếp — AC-16. Sai thì
  chỉ đổi cách quy giờ.
- **GĐ-02:** Đặt qua chat là đặt cho chính người chat; bệnh nhân muốn đặt hộ người thân dùng form trang chủ — AC-30.
  Sai thì thẻ xác nhận cần thêm phần "đặt cho người khác".
- **GĐ-03:** Ca trực là phân ca của admin (lịch làm việc), không xét số chỗ còn trống của ca; hết chỗ thì báo lúc xác
  nhận (AC-31) — AC-16, AC-20. Sai thì cần đọc thêm sức chứa ca.
- **GĐ-04:** Đề xuất bác sĩ (AC-20) gồm cả bác sĩ không nhận chỉ định; khi khách muốn chỉ định thì chỉ cho chọn bác sĩ
  nhận chỉ định, bác sĩ kia thì đặt theo khoa — AC-28. Sai thì lọc ngay từ AC-20.
- **GĐ-05:** Câu trả lời vẫn ngắn (tối đa ~6 câu); danh sách bác sĩ chi tiết nằm ở phần hệ thống hiển thị (AC-23), chữ
  model chỉ nhắc tên ngắn — AC-20.
