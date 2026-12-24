# BA SPEC: Chat AI — ô nhập, giờ khám, dừng trả lời, xác nhận và gợi ý

- **Trạng thái:** Đã phê duyệt (2026-12-24)
- **Độ phức tạp:** Trung bình
- **Domain:** Trợ lý AI (mở rộng `ai-doctor-booking-ba-spec.md`, `patient-ai-assistant-ba-spec.md`)

## 1. Tổng quan & Mục tiêu

Khách đặt lịch qua chat đúng giờ mình muốn thay vì luôn bị xếp vào đầu ca, dừng được câu trả lời đang chạy, biết chắc
lịch đã đặt hay chưa, và ít phải gõ nhờ các câu gợi ý. Áp dụng cho khung nổi ở trang chủ và trang "Trợ lý y tế".

## 2. Danh sách User Stories

- **US-01:** Với vai trò là người chat, tôi muốn ô nhập trống ngay sau khi gửi, để không gửi nhầm câu cũ.
- **US-02:** Với vai trò là người đặt lịch, tôi muốn chọn được giờ khám cụ thể, để không bị xếp mặc định vào đầu ca.
- **US-03:** Với vai trò là người chat, tôi muốn dừng câu trả lời đang chạy, để hỏi câu khác mà không phải chờ.
- **US-04:** Với vai trò là người đặt lịch, tôi muốn nhận tin xác nhận đã đặt trong hội thoại, để biết chắc lịch đã có.
- **US-05:** Với vai trò là người chat, tôi muốn có câu gợi ý bấm được theo từng bước đặt lịch, để đỡ phải gõ.

## 3. Tiêu chí nghiệm thu (BDD)

### Ô nhập (US-01)

- **AC-01 (Luồng chính):** Với điều kiện đã gõ câu hỏi, khi gửi, thì ô nhập trống ngay, không đợi AI trả lời xong; đóng
  rồi mở lại khung chat thì ô nhập vẫn trống và hội thoại vẫn còn.
- **AC-02 (Hồi quy):** Với điều kiện nhân viên trả lời khách ở chat CSKH mà gửi lỗi, khi lỗi xảy ra, thì nội dung trong ô
  nhập vẫn được giữ như hiện nay.

### Giờ khám (US-02)

- **AC-03 (Luồng chính):** Với điều kiện khách nêu giờ ("9h", "9 giờ 30", "9 rưỡi", "14:00", "3 giờ chiều") và chỉ định
  bác sĩ, khi thẻ xác nhận hiện, thì thẻ chọn sẵn đúng giờ đó nếu còn trống; bấm xác nhận thì lịch được tạo đúng giờ đó.
- **AC-04 (Trường hợp biên):** Với điều kiện giờ khách nêu đã kín, đã qua hoặc không trùng khung giờ khám, khi thẻ hiện,
  thì chọn sẵn giờ trống gần nhất trong ca và nói rõ giờ khách muốn không còn.
- **AC-05 (Luồng chính):** Với điều kiện đã chỉ định bác sĩ, khi thẻ hiện, thì có danh sách giờ còn trống để đổi. Khách
  chưa nêu giờ thì chọn sẵn giờ trống sớm nhất và hiện rõ giờ này trước khi khách xác nhận.
- **AC-06 (Luồng chính):** Với điều kiện không chỉ định bác sĩ mà có nêu giờ, khi đặt, thì thẻ hiện "Giờ mong muốn", nói
  rõ phòng khám sẽ xếp giờ, và phần triệu chứng của lịch có "Giờ mong muốn: HH:mm" để lễ tân thấy.
- **AC-07 (Trường hợp biên):** Với điều kiện bác sĩ đã kín cả ca, khi chốt lịch, thì AI nói rõ đã kín và nêu ca khác,
  không hiện thẻ xác nhận.
- **AC-08 (Trường hợp biên):** Với điều kiện giờ vừa bị người khác đặt, khi bấm xác nhận, thì báo lỗi, cho chọn giờ khác
  ngay trên thẻ, không tự đổi giờ thay khách.
- **AC-09 (Luồng chính):** Với điều kiện khách hỏi theo giờ ("9h sáng mai có bác sĩ nào"), khi trả lời, thì hệ thống tự
  tra ca chứa giờ đó và đưa cho AI; giờ ngoài mọi ca thì nói ngoài giờ khám và nêu các ca trong ngày.
- **AC-10 (Hồi quy):** Với điều kiện đặt bằng form trang chủ (không gửi giờ), khi đặt, thì cách xếp giờ giữ như cũ.

### Dừng trả lời (US-03)

- **AC-11 (Luồng chính):** Với điều kiện AI đang trả lời, khi bấm nút dừng (thay chỗ nút gửi), thì dừng ngay, hiện "Đã
  dừng trả lời" kèm "Gửi lại", và gõ được câu mới liền.
- **AC-12 (Trường hợp biên):** Với điều kiện đã dừng, khi phần trả lời cũ tới muộn, thì không chèn vào hội thoại.

### Xác nhận đã đặt (US-04)

- **AC-13 (Luồng chính):** Với điều kiện đặt thành công, khi có kết quả, thì câu "Lịch chưa được đặt" được thay bằng tin
  xác nhận gồm mã lịch, ngày, ca, giờ (hoặc phòng khám sẽ xếp giờ), khoa và bác sĩ.
- **AC-14 (Luồng chính):** Với điều kiện vừa đặt xong, khi hỏi tiếp trong cùng hội thoại, thì AI biết lịch đã đặt và
  không trả lời là chưa đặt.

### Gợi ý (US-05)

- **AC-15 (Luồng chính):** Với điều kiện khung nổi ở trang chủ chưa có câu hỏi, khi mở, thì có các câu gợi ý mở đầu.
- **AC-16 (Luồng chính):** Với điều kiện AI vừa gợi ý khoa mà chưa có thẻ xác nhận, khi trả lời xong, thì có gợi ý đặt ca
  sớm nhất, sáng mai, chiều mai, để phòng khám xếp bác sĩ. Bấm vào là gửi luôn câu đó.
- **AC-17 (Luồng chính):** Với điều kiện vừa đặt xong, khi hiện tin xác nhận, thì gợi ý đổi sang câu hỏi sau khi đặt
  (địa chỉ, giờ làm việc).
- **AC-18 (Trường hợp biên):** Với điều kiện có dấu hiệu cấp cứu, AI đang trả lời hoặc thẻ xác nhận đang mở, khi hiển
  thị, thì không có gợi ý.

## 4. Ảnh hưởng liên Capability

- **Capability đang sửa:** trợ lý AI (`ai`). Domain chưa có KB.
- **Có thể bị ảnh hưởng:** `booking` (API đặt lịch của khách và bệnh nhân nhận thêm giờ khám tuỳ chọn); chat CSKH (dùng
  chung ô nhập `Composer`). Không đổi DB, không đổi quyền.
- **Hồi quy cho QA:** form đặt lịch trang chủ, chat CSKH hai phía, cảnh báo cấp cứu, thẻ xác nhận hiện có.

## 5. Giả định

- **GĐ-01:** Khách không nêu giờ thì thẻ chọn sẵn giờ trống sớm nhất, khách đổi được — AC-05. Sai thì bắt buộc tự chọn.
- **GĐ-02:** Dừng trả lời vẫn tính vào giới hạn 20 câu / 10 phút — AC-11. Sai thì phải hoàn lượt.
- **GĐ-03:** Huỷ lịch đã đặt vẫn làm ở "Lịch hẹn của tôi"; "huỷ prompt" chỉ là dừng câu trả lời — AC-11.

## 6. Kết quả QA (2026-12-24)

Chạy thật bằng model `gemma4:e4b` trên DB tạm, trang "Trợ lý y tế" (đã đăng nhập) và khung nổi trang chủ.

| AC | Cách kiểm | Kết quả |
|---|---|---|
| AC-01 | Chạy thật, cả hai nơi | Pass |
| AC-02 | Đọc code: `Composer` giữ nội dung khi `onSend` trả false, không đổi | Chưa chạy thật |
| AC-03, AC-05 | Unit test; chạy thật (9h sáng mai, nhớ giờ qua hai lượt) | Pass |
| AC-04, AC-07 | Unit test (`finish_*`) | Pass |
| AC-06 | Unit test; model thật trả đúng giờ mong muốn | Pass (chưa bấm đặt thật) |
| AC-08 | Chạy thật: khách khác giành 09:00, chọn lại 09:10 | Pass |
| AC-09 | Unit test; chạy thật | Pass |
| AC-10 | Test tích hợp `WebBookingIntegrationTest` | Pass |
| AC-11 | Chạy thật (khung trang chủ) | Pass |
| AC-12 | Đọc code, review độc lập | Chưa có test tự động |
| AC-13, AC-14 | Unit test; chạy thật | Pass |
| AC-15, AC-16, AC-17 | Chạy thật | Pass |
| AC-18 | Chạy thật khi đang trả lời và khi thẻ mở; cấp cứu: đọc code | Pass một phần |
