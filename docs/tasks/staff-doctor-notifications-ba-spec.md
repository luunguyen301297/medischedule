# BA SPEC: Thông báo In-App cho Lễ tân và Bác sĩ (Polling)

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Trung bình
- **Domain:** notification / booking / emr

## 1. Tổng quan & Mục tiêu

Bổ sung hệ thống thông báo trong ứng dụng (`IN_APP`) cho hai vai trò vận hành chính tại phòng khám là **Lễ tân** (`RECEPTIONIST`) và **Bác sĩ** (`DOCTOR`), sử dụng cơ chế **Polling** (tự động hỏi lại định kỳ mỗi 10 giây khi tab đang mở, đồng bộ với cách vận hành của các màn hình hàng đợi hiện tại).

Mục tiêu:
- Giúp **Lễ tân** nắm bắt kịp thời lịch đặt mới từ web, yêu cầu đặt bác sĩ mới, lịch bị hủy và lượt khám vừa hoàn tất để thu phí/check-out.
- Giúp **Bác sĩ** biết ngay khi có bệnh nhân check-in vào hàng đợi, bệnh nhân được điều phối/đổi STT, lịch bị hủy hoặc có kết quả xét nghiệm/CLS trả về.
- Chuẩn hóa trải nghiệm chuông thông báo dùng chung (huy hiệu chưa đọc, lọc chưa đọc, đánh dấu tất cả đã đọc, bấm thông báo để điều hướng đến đúng màn hình xử lý, hiển thị thông báo nổi nhẹ khi có tin mới).

## 2. Danh sách User Stories

- **US-01:** Với vai trò là Lễ tân, tôi muốn thấy chuông thông báo kèm số lượng tin chưa đọc ở thanh điều hướng, để không bỏ sót các sự kiện cần xử lý ngay.
- **US-02:** Với vai trò là Lễ tân, tôi muốn nhận thông báo khi có bệnh nhân đặt lịch mới qua web, gửi yêu cầu đặt bác sĩ, hủy lịch, hoặc khi bác sĩ hoàn tất lượt khám, để chủ động tiếp đón, điều phối và check-out thanh toán.
- **US-03:** Với vai trò là Bác sĩ, tôi muốn nhận thông báo khi có bệnh nhân mới check-in vào hàng đợi của mình, khi được điều phối bệnh nhân từ bác sĩ khác, khi lịch đã check-in bị hủy, hoặc khi kỹ thuật viên trả kết quả xét nghiệm, để kịp thời gọi khám và đọc kết quả.
- **US-04:** Với vai trò là Lễ tân hoặc Bác sĩ, tôi muốn bấm vào từng thông báo để chuyển thẳng đến màn hình tương ứng và có nút đánh dấu tất cả đã đọc, để thao tác nhanh và giữ hộp thư gọn gàng.

## 3. Tiêu chí nghiệm thu (BDD)

- **AC-01 (Chuông thông báo Lễ tân):** Với điều kiện người dùng đăng nhập với vai trò `RECEPTIONIST` hoặc `ADMIN` tại khu `/admin/*`, khi vào giao diện quản trị, thì thanh điều hướng hiển thị biểu tượng chuông thông báo với huy hiệu số tin chưa đọc (quá `9` hiển thị `9+`), tự cập nhật định kỳ mỗi `10 giây` khi tab đang hoạt động và khi quay lại cửa sổ trình duyệt.
- **AC-02 (Sự kiện đặt lịch mới cho Lễ tân):** Với điều kiện bệnh nhân tự đặt lịch thành công trên kênh web, khi giao dịch đặt lịch hoàn tất, thì tất cả tài khoản `RECEPTIONIST` đang hoạt động nhận được 1 thông báo `APPOINTMENT_CREATED` kèm mã lịch và thông tin buổi/ngày khám; bấm vào thông báo sẽ điều hướng tới `/admin/bookings`.
- **AC-03 (Sự kiện yêu cầu đặt bác sĩ mới cho Lễ tân):** Với điều kiện bệnh nhân gửi yêu cầu đặt đích danh bác sĩ, khi yêu cầu được lưu ở trạng thái chờ xử lý, thì tất cả tài khoản `RECEPTIONIST` đang hoạt động nhận được 1 thông báo `DOCTOR_REQUEST_CREATED`; bấm vào thông báo sẽ điều hướng tới `/admin/reception` (tab Yêu cầu đặt bác sĩ).
- **AC-04 (Sự kiện hủy lịch cho Lễ tân và Bác sĩ):** Với điều kiện một lịch hẹn bị hủy, khi trạng thái lịch chuyển sang `CANCELLED`, thì tất cả `RECEPTIONIST` đang hoạt động nhận thông báo `APPOINTMENT_CANCELLED`; nếu lịch đó đã được gán bác sĩ và đang ở trạng thái `CHECKED_IN` trong ngày, thì bác sĩ phụ trách cũng nhận thông báo `APPOINTMENT_CANCELLED`.
- **AC-05 (Sự kiện bác sĩ hoàn tất khám cho Lễ tân):** Với điều kiện bác sĩ hoàn tất lượt khám (`COMPLETED`), khi hồ sơ khám được chốt xong, thì tất cả `RECEPTIONIST` đang hoạt động nhận được thông báo `DOCTOR_VISIT_COMPLETED` nhắc chờ check-out/thanh toán; bấm vào thông báo sẽ điều hướng tới `/admin/reception`.
- **AC-06 (Sự kiện check-in & tiếp nhận vãng lai cho Bác sĩ):** Với điều kiện lễ tân check-in một lịch hẹn hoặc tiếp nhận khách vãng lai cho bác sĩ X, khi bệnh nhân được cấp STT (`CHECKED_IN`), thì tài khoản bác sĩ X nhận được thông báo `PATIENT_CHECKED_IN` kèm tên bệnh nhân và STT; bấm vào thông báo sẽ điều hướng tới `/doctor`.
- **AC-07 (Sự kiện điều phối sang bác sĩ khác cho Bác sĩ):** Với điều kiện lễ tân điều phối/chuyển một lịch hẹn sang bác sĩ Y (hỗ trợ cả trạng thái `BOOKED` và `CHECKED_IN`), khi điều phối thành công, thì bác sĩ Y nhận được thông báo `APPOINTMENT_REASSIGNED`.
- **AC-08 (Sự kiện trả kết quả xét nghiệm cho Bác sĩ):** Với điều kiện kỹ thuật viên xét nghiệm hoàn tất trả kết quả cho một chỉ định CLS, khi kết quả được lưu và chuyển trạng thái hoàn tất, thì bác sĩ chỉ định (hoặc bác sĩ phụ trách lượt khám) nhận được thông báo `LAB_RESULT_READY` kèm tên bệnh nhân; bấm vào thông báo sẽ điều hướng tới `/doctor`.
- **AC-09 (Thao tác đọc & lọc thông báo):** Với điều kiện người dùng mở bảng danh sách thông báo của chuông, khi xem danh sách hoặc bấm nút "Đọc tất cả", thì hệ thống cho phép lọc `Tất cả` / `Chưa đọc`, đánh dấu tất cả thông báo của riêng người dùng đó thành đã đọc (`POST /api/notifications/read-all`), và cập nhật huy hiệu về `0`.
- **AC-10 (Thông báo nổi khi có tin mới - trường hợp biên):** Với điều kiện người dùng đang mở trang và không mở popover chuông, khi chu kỳ polling phát hiện số lượng tin chưa đọc tăng lên so với lần kiểm tra trước (không tính lần tải trang đầu tiên), thì giao diện hiển thị 1 thông báo nổi nhẹ góc màn hình báo có thông báo mới.
- **AC-11 (Cô lập dữ liệu & phân quyền):** Với điều kiện người dùng bất kỳ gọi các API `/api/notifications*`, khi chưa đăng nhập thì trả về `401`, và khi đã đăng nhập thì chỉ xem hoặc đánh dấu đã đọc các thông báo có `userId` trùng với tài khoản của chính mình (không xem/sửa được thông báo của vai trò hay người khác).
- **AC-12 (Lỗi gửi thông báo không làm hỏng nghiệp vụ chính - trường hợp biên):** Với điều kiện có sự cố khi tạo thông báo phụ trợ, khi thực hiện đặt lịch / check-in / hoàn tất khám / trả kết quả xét nghiệm, thì giao dịch nghiệp vụ chính vẫn thành công bình thường và lỗi thông báo được ghi log an toàn.

## 4. Ảnh hưởng liên Capability

Bỏ qua mục này vì tính năng triển khai theo Full Pipeline mở rộng trên nhiều module (`notification`, `booking`, `emr`).

## 5. Giả định

- **GĐ-01:** Thông báo cho Lễ tân được gửi tới toàn bộ tài khoản có vai trò `RECEPTIONIST` và trạng thái đang hoạt động (`active = true`), không gửi trùng cho `ADMIN` để tránh nhiễu cho tài khoản quản trị — áp dụng cho US-02, AC-02..AC-05. Nếu sai thì chỉ cần điều chỉnh danh sách role nhận trong helper gửi thông báo theo vai trò.
- **GĐ-02:** Chu kỳ Polling dùng chung cho chuông Lễ tân và Bác sĩ là `10 giây` (`10_000` ms) kèm `refetchOnWindowFocus: true`, tạm ngừng khi tab chạy nền (`refetchIntervalInBackground: false`) — áp dụng cho US-01, AC-01. Nếu sai thì chỉ cần đổi hằng số `10_000`.
- **GĐ-03:** Khi lễ tân tự đặt lịch hộ bệnh nhân tại quầy (`bookedByStaff`), không gửi thông báo `APPOINTMENT_CREATED` cho chính lễ tân để tránh tự làm phiền — áp dụng cho AC-02. Nếu sai thì bỏ điều kiện kiểm tra kênh đặt lịch.
