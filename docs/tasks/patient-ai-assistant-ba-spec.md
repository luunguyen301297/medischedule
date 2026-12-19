# BA SPEC: Hoàn thiện trải nghiệm Bệnh nhân — Trợ lý AI, đặt lịch và nhắc chăm sóc

- **Trạng thái:** Nháp — chờ người dùng duyệt
- **Độ phức tạp:** Lớn
- **Domain:** Bệnh nhân / Trợ lý AI / Chăm sóc sau khám

## 1. Tổng quan & Mục tiêu

Hoàn thiện trải nghiệm bệnh nhân đã đăng nhập để Trợ lý y tế AI là luồng đặt lịch chính, đồng thời vẫn giữ cách đặt lịch thủ công làm phương án dự phòng. Trợ lý dùng nội dung y tế đã được phòng khám phê duyệt và, khi bệnh nhân đồng ý, chỉ tham khảo những thông tin bệnh án của chính bệnh nhân có liên quan. AI hỗ trợ sàng lọc thông tin, gợi ý chuyên khoa/bác sĩ và đặt lịch; không đưa ra chẩn đoán xác định, kê thuốc hoặc thay thế bác sĩ.

Bổ sung nhắc tái khám và nhắc uống thuốc tự động qua thông báo trong ứng dụng để bệnh nhân không bỏ lỡ lịch chăm sóc. Khách chưa đăng nhập tiếp tục dùng form đặt lịch công khai. Các chức năng hiện có như lịch hẹn, hồ sơ khám, lịch sử khám và xem/so sánh kết quả xét nghiệm được giữ lại.

**Phạm vi đợt này:**
- Bệnh nhân đăng nhập: AI là lựa chọn đặt lịch chính; có lối đặt thủ công dự phòng.
- Khách chưa đăng nhập: giữ nguyên form công khai.
- AI sử dụng thông tin triệu chứng người bệnh chủ động nhập; chỉ bổ sung thông tin bệnh án của chính người bệnh khi họ đồng ý.
- Nhắc tái khám: gửi thông báo trong ứng dụng trước ngày hẹn 3 ngày và 1 ngày.
- Nhắc thuốc: dùng giờ bác sĩ đã ghi nếu có; nếu toa chưa có giờ cụ thể, bệnh nhân có thể tự đặt giờ theo hướng dẫn trên toa. Thông báo trong ứng dụng.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn bắt đầu từ Trợ lý y tế và được AI hỗ trợ đặt lịch, để không phải tự tìm bác sĩ và giờ khám giữa nhiều màn hình.
- **US-02:** Với vai trò là bệnh nhân, tôi muốn có thể chuyển sang form đặt lịch thủ công khi cần, để vẫn đặt được lịch nếu AI không hiểu yêu cầu hoặc không khả dụng.
- **US-03:** Với vai trò là bệnh nhân, tôi muốn AI chỉ tham khảo dữ liệu bệnh án liên quan của chính tôi khi tôi đồng ý, để nhận gợi ý phù hợp hơn mà vẫn kiểm soát dữ liệu sức khỏe cá nhân.
- **US-04:** Với vai trò là bệnh nhân, tôi muốn AI giải thích giới hạn của câu trả lời và gợi ý chuyên khoa/bác sĩ thay vì chẩn đoán, để không nhầm tư vấn tự động với kết luận y khoa.
- **US-05:** Với vai trò là bệnh nhân có ngày tái khám do bác sĩ hẹn, tôi muốn nhận thông báo trong ứng dụng trước ngày đó 3 ngày và 1 ngày, để chủ động đặt lịch và không bị nhắc nếu đã đặt.
- **US-06:** Với vai trò là bệnh nhân đang dùng thuốc, tôi muốn nhận lời nhắc theo giờ bác sĩ chỉ định có cấu trúc hoặc giờ tôi tự đặt riêng cho từng thuốc, để nhớ lịch dùng thuốc mà không làm thay đổi hướng dẫn điều trị.
- **US-07:** Với vai trò là bệnh nhân, tôi muốn xem lịch sử khám, bệnh án, đơn thuốc và kết quả xét nghiệm như hiện nay, để tiếp tục theo dõi quá trình chăm sóc của mình.

## 3. Tiêu chí nghiệm thu (BDD)

### Trợ lý AI là luồng chính, có phương án thủ công (US-01, US-02)

- **AC-01 (Luồng chính):** Với điều kiện bệnh nhân đã đăng nhập và mở khu bệnh nhân, khi vào trang chủ khu bệnh nhân, thì Trợ lý y tế AI là nội dung chính được hiển thị.
- **AC-02 (Luồng chính):** Với điều kiện bệnh nhân muốn đặt lịch, khi bắt đầu từ Trợ lý AI, thì AI hỏi/thu thập đủ thông tin cần thiết, đề xuất chuyên khoa/bác sĩ/ca phù hợp và cho phép tiếp tục đặt trong cuộc trò chuyện.
- **AC-03 (Xác nhận đặt lịch):** Với điều kiện AI đã thu thập đủ thông tin đặt lịch, khi chưa có hành động xác nhận rõ ràng của bệnh nhân, thì hệ thống chưa tạo lịch hẹn.
- **AC-04 (Xác nhận đặt lịch):** Với điều kiện bệnh nhân xem thẻ xác nhận, khi nội dung được hiển thị, thì có ngày, buổi/giờ, chuyên khoa, bác sĩ được chọn hoặc thông báo phòng khám sẽ xếp bác sĩ; bệnh nhân có thể xác nhận hoặc sửa trước khi tạo lịch.
- **AC-05 (Lỗi/ca không còn):** Với điều kiện ca hoặc bác sĩ vừa hết chỗ/không còn khả dụng, khi bệnh nhân xác nhận, thì lịch không được tạo sai; AI nêu lý do và cho chọn phương án khác mà không làm mất nội dung hội thoại.
- **AC-06 (Trường hợp biên):** Với điều kiện AI không hiểu yêu cầu, không có đủ thông tin hoặc dịch vụ AI không khả dụng, khi bệnh nhân muốn tiếp tục đặt lịch, thì có lối mở form đặt lịch thủ công.
- **AC-07 (Khách chưa đăng nhập):** Với điều kiện khách chưa đăng nhập, khi mở chức năng đặt lịch công khai, thì form đặt lịch hiện có vẫn sử dụng được như trước.
- **AC-08 (Hồi quy):** Với điều kiện bệnh nhân đã có lịch hẹn, khi mở khu bệnh nhân, thì các chức năng xem/hủy/đổi lịch theo quyền hiện có vẫn hoạt động, không bị thay bằng luồng tạo lịch qua AI.

### Dữ liệu bệnh án và giới hạn tư vấn AI (US-03, US-04)

- **AC-09 (Đồng ý sử dụng dữ liệu):** Với điều kiện bệnh nhân bắt đầu cuộc trò chuyện mới và AI có thể dùng bệnh án để cá nhân hóa gợi ý, trước khi đọc bệnh án thì hệ thống giải thích các nhóm dữ liệu có thể dùng và xin đồng ý rõ ràng; mặc định chưa đồng ý. Nếu bệnh nhân không đồng ý, AI chỉ dùng nội dung bệnh nhân nhập trong cuộc trò chuyện và dữ liệu phòng khám cần cho việc đặt lịch.
- **AC-10 (Giới hạn dữ liệu):** Với điều kiện bệnh nhân đồng ý, khi AI cần tham khảo bệnh án, thì chỉ dùng thông tin liên quan trong hồ sơ của chính bệnh nhân (dị ứng, bệnh nền đang theo dõi, thuốc đang dùng, chẩn đoán và tóm tắt xét nghiệm liên quan); không lấy hồ sơ người khác, không đưa toàn bộ bệnh án hoặc file y tế vào cuộc trò chuyện nếu không cần thiết.
- **AC-11 (Từ chối/rút lại đồng ý):** Với điều kiện bệnh nhân không đồng ý hoặc rút lại đồng ý trong cuộc trò chuyện, khi tiếp tục sử dụng trợ lý, thì AI không dùng thêm dữ liệu bệnh án; bệnh nhân vẫn có thể hỏi đáp thông thường và dùng form đặt lịch.
- **AC-12 (Không chẩn đoán):** Với điều kiện bệnh nhân mô tả triệu chứng hoặc gửi ảnh, khi AI trả lời, thì không khẳng định bệnh, không kê thuốc/liều dùng và không trình bày gợi ý như chẩn đoán xác định; AI có thể gợi ý chuyên khoa, mức độ cần đi khám và khuyên gặp nhân viên y tế.
- **AC-13 (Nội dung thiếu căn cứ):** Với điều kiện nội dung y tế đã được phòng khám phê duyệt không đủ để trả lời, khi AI nhận câu hỏi, thì AI nói rõ chưa đủ cơ sở để kết luận và hướng người bệnh liên hệ/đặt lịch với bác sĩ, không tự bịa thông tin hoặc dựa vào nội dung chưa được phê duyệt.
- **AC-14 (Dấu hiệu cấp cứu):** Với điều kiện nội dung có dấu hiệu cấp cứu theo quy tắc hiện hành, khi AI phản hồi, thì ưu tiên hướng dẫn tìm trợ giúp y tế khẩn cấp; không thúc đẩy đặt lịch thông thường thay cho cấp cứu.
- **AC-15 (Không lưu hội thoại):** Với điều kiện bệnh nhân trò chuyện, khi cuộc trò chuyện kết thúc, thì thông tin bệnh án được dùng cho lần tư vấn không bị lưu thành nội dung chat lâu dài ngoài các dữ liệu nghiệp vụ cần thiết để tạo lịch, theo chính sách lưu dữ liệu của hệ thống.

### Nhắc tái khám tự động (US-05)

- **AC-16 (Nhắc đúng thời điểm):** Với điều kiện bệnh án đã ký có ngày tái khám và bệnh nhân có tài khoản, khi tới 09:00 vào ngày trước tái khám 3 ngày và 1 ngày theo giờ Việt Nam, thì bệnh nhân nhận thông báo trong ứng dụng cho từng mốc.
- **AC-17 (Không nhắc khi đã đặt):** Với điều kiện trước một mốc nhắc bệnh nhân đã có lịch tái khám chưa bị hủy, khi hệ thống xét gửi nhắc, thì bỏ qua mốc đó.
- **AC-18 (Chống gửi trùng):** Với điều kiện cùng một bệnh án và cùng một mốc nhắc, khi tiến trình gửi được chạy lặp lại, thì bệnh nhân không nhận nhiều thông báo trùng cho cùng mốc.
- **AC-19 (Thiếu điều kiện nhận):** Với điều kiện hồ sơ không gắn tài khoản bệnh nhân hoặc ngày tái khám đã qua, khi tiến trình gửi nhắc chạy, thì không tạo thông báo sai người/sai thời điểm.
- **AC-20 (Nội dung):** Với điều kiện bệnh nhân nhận thông báo tái khám, khi mở thông báo, thì thấy ngày tái khám và có đường dẫn tới luồng đặt lịch hiện có; nếu ngày hẹn đã qua thì bệnh nhân được tự chọn ngày mới.

### Nhắc uống thuốc (US-06)

- **AC-21 (Lịch do bác sĩ ghi):** Với điều kiện một thuốc có giờ nhắc do bác sĩ ghi rõ trong dữ liệu có cấu trúc và gắn với chính thuốc đó, khi tới giờ theo múi giờ Việt Nam trong thời gian đơn còn hiệu lực, thì bệnh nhân nhận thông báo trong ứng dụng theo giờ đó.
- **AC-22 (Bệnh nhân tự đặt giờ):** Với điều kiện thuốc chưa có giờ nhắc riêng được bác sĩ ghi trong dữ liệu có cấu trúc, khi bệnh nhân muốn bật nhắc, thì có thể tự đặt giờ nhắc riêng cho thuốc đó theo toa; hệ thống không tự đọc/đoán giờ từ phần liều dùng dạng chữ và không thay đổi liều/tần suất dùng thuốc.
- **AC-23 (Tắt hoặc cập nhật nhắc):** Với điều kiện thuốc/kế hoạch đã kết thúc, bị ngừng hoặc bệnh nhân tắt nhắc, khi lịch nhắc đến hạn, thì không gửi thông báo tiếp theo cho lịch đó.
- **AC-24 (Thao tác với lời nhắc):** Với điều kiện bệnh nhân mở thông báo thuốc, khi chọn đã uống hoặc nhắc lại sau 15 phút/1 giờ, thì lời nhắc được đánh dấu đã xử lý hoặc được lên lịch nhắc lại; lựa chọn này không được coi là xác nhận tuân thủ điều trị để báo cáo cho bác sĩ và không thay đổi đơn thuốc/hướng dẫn của bác sĩ.
- **AC-25 (Không có giờ nhắc):** Với điều kiện không có giờ bác sĩ ghi và bệnh nhân chưa tự đặt giờ, khi tới thời điểm trong ngày, thì hệ thống không tự tạo lịch nhắc thuốc.
- **AC-26 (Riêng tư):** Với điều kiện gửi lời nhắc thuốc, khi thông báo hiển thị trên thiết bị/khu bệnh nhân, thì chỉ hiển thị thông tin cần để nhận biết lời nhắc; không để người khác truy cập dữ liệu bệnh án của bệnh nhân.

### Giữ khu vực bệnh nhân hiện có (US-07)

- **AC-27 (Hồi quy bệnh án):** Với điều kiện bệnh nhân mở lịch sử khám hoặc hồ sơ một lần khám, khi tải dữ liệu, thì chẩn đoán do bác sĩ ghi, đơn thuốc và kết quả xét nghiệm hiện có vẫn được xem theo quyền hiện hành.
- **AC-28 (So sánh xét nghiệm):** Với điều kiện đã có nhiều kết quả cùng chỉ số, khi mở phần tổng hợp bệnh án, thì các kết quả có thể tiếp tục được so sánh theo thời gian như hiện tại.

## 5. Giả định

- **GĐ-01:** AI chỉ dùng dữ liệu bệnh án tạm thời cho lần tư vấn, không lưu cuộc trò chuyện; lịch sử bệnh án gốc vẫn lưu theo nghiệp vụ hiện có — áp dụng AC-09..AC-15. Nếu sai, cần chốt chính sách lưu, thời hạn và quyền truy cập trước khi thiết kế.
- **GĐ-02:** Thông báo tái khám và thuốc trong phạm vi đợt này chỉ dùng kênh trong ứng dụng; chưa bao gồm SMS, Zalo, email hoặc push ngoài ứng dụng — áp dụng AC-16..AC-26.
- **GĐ-03:** Với lời nhắc thuốc do bệnh nhân tự đặt, nội dung và giờ nhắc không được diễn giải thành chỉ dẫn y khoa; bệnh nhân tự đối chiếu toa và có thể tắt nhắc — áp dụng AC-22..AC-25.
- **GĐ-04:** Người dùng của các luồng cá nhân hóa là bệnh nhân đã đăng nhập; khách chưa đăng nhập vẫn dùng form đặt lịch công khai và không được truy cập bệnh án — áp dụng AC-01, AC-07, AC-09..AC-11.
- **GĐ-05:** Đồng ý dùng bệnh án được hỏi theo từng cuộc trò chuyện mới, mặc định tắt; rút lại đồng ý có hiệu lực ngay trong cuộc trò chuyện hiện tại — áp dụng AC-09..AC-11. Nếu muốn ghi nhớ lựa chọn giữa các lần chat thì cần quy định thêm cách quản lý và rút lại quyền.
- **GĐ-06:** Hai mốc nhắc tái khám được gửi lúc 09:00 theo giờ Việt Nam — áp dụng AC-16. Nếu phòng khám muốn giờ gửi khác, cần đổi trước khi thiết kế.
- **GĐ-07:** Khi bệnh nhân chọn nhắc lại lời nhắc thuốc, các lựa chọn ban đầu là sau 15 phút hoặc 1 giờ; trạng thái chỉ phục vụ xử lý lời nhắc, không tạo hồ sơ tuân thủ thuốc — áp dụng AC-24. Nếu muốn thời lượng khác, cần đổi ở GATE 3.
- **GĐ-08:** Không mở rộng màn kê đơn của bác sĩ trong task này. Chỉ dùng giờ bác sĩ ghi nếu giờ đó đã có cấu trúc và gắn với từng thuốc; hiện tại toa có liều dùng dạng chữ nên bệnh nhân tự đặt giờ cho từng thuốc, không tự phân tích văn bản — áp dụng AC-21..AC-22.
