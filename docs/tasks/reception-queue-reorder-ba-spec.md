# BA SPEC: Dashboard Điều Phối & Chỉnh Sửa Số Thứ Tự (STT) Thủ Công Cho Lễ Tân

- **Trạng thái:** Nháp
- **Độ phức tạp:** Trung bình
- **Domain:** booking (Lễ tân — Hàng đợi phòng khám)

## 1. Tổng quan & Mục tiêu

Hiện tại hệ thống chỉ tự động cấp số thứ tự (`queue_number`) tăng dần (`max + 1`) khi bệnh nhân check-in, tiếp nhận vãng lai hoặc đổi bác sĩ, chưa cho phép lễ tân điều chỉnh thứ tự khám trong hàng chờ. Trên thực tế tại phòng khám, lễ tân thường cần đôn ưu tiên bệnh nhân cấp cứu, người cao tuổi, trẻ nhỏ hoặc điều chỉnh lại thứ tự khi có bệnh nhân đến muộn / đổi nhu cầu.

Tính năng này nâng cấp **Tab Hàng đợi phòng khám** (`/admin/reception`) thành **Dashboard điều phối & chỉnh sửa STT thủ công**, cho phép lễ tân:
- Quan sát nhanh toàn cảnh hàng đợi hôm nay (KPI tổng hợp và bệnh nhân kế tiếp chuẩn bị gọi vào khám ở từng phòng).
- Điều chỉnh thứ tự khám thủ công cho các bệnh nhân đang chờ (`CHECKED_IN`) trong cùng ca bác sĩ bằng nhiều cách linh hoạt (Lên/Xuống, Đôn ưu tiên lên đầu hàng chờ, hoặc chọn/nhập vị trí STT mới).
- Tự động dồn số thứ tự hợp lệ trong ca để không bao giờ trùng STT và cập nhật trực tiếp lên `appointment.queue_number` trong hệ thống để cả lễ tân lẫn bác sĩ đồng bộ biết số tiếp theo cần gọi.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là Lễ tân (hoặc Quản trị viên), tôi muốn xem bảng tổng quan KPI hàng đợi hôm nay (tổng đang chờ, đang khám, đã khám, số ca chờ quá lâu) và làm nổi bật bệnh nhân kế tiếp cần gọi ở mỗi phòng khám, để nắm bắt ngay tình trạng quá tải và điều phối kịp thời.
- **US-02:** Với vai trò là Lễ tân (hoặc Quản trị viên), tôi muốn di chuyển nhanh một bệnh nhân đang chờ (`CHECKED_IN`) lên một bậc, xuống một bậc hoặc đôn ưu tiên lên đầu hàng chờ của ca bác sĩ đó, để xử lý linh hoạt các trường hợp ưu tiên tại quầy.
- **US-03:** Với vai trò là Lễ tân (hoặc Quản trị viên), tôi muốn chọn hoặc nhập một số STT đích cụ thể trong danh sách đang chờ để chèn bệnh nhân vào đúng vị trí mong muốn (các bệnh nhân khác đang chờ tự động dồn thứ tự), để điều chỉnh chính xác khi hàng đợi dài.
- **US-04:** Với vai trò là Lễ tân (hoặc Quản trị viên), tôi muốn hệ thống khóa cứng STT của bệnh nhân đang khám (`IN_PROGRESS`) và đã khám (`DONE`), chỉ sắp xếp lại giữa các bệnh nhân đang chờ (`CHECKED_IN`), để không làm sai lệch lịch sử lượt đã gọi khám.
- **US-05:** Với vai trò là Lễ tân (hoặc Quản trị viên), tôi muốn việc đổi STT chỉ cập nhật trực tiếp trên hệ thống (không gửi thông báo In-App cho bệnh nhân) và đồng bộ ngay cho màn hình bác sĩ gọi số tiếp theo cũng như chức năng in lại phiếu STT, để thao tác tại quầy nhanh gọn và nhất quán.

## 3. Tiêu chí nghiệm thu (BDD)

- **AC-01 (Luồng chính — Dashboard KPI & Gọi số tiếp theo):** Với điều kiện Lễ tân mở Tab "Hàng đợi phòng khám" tại `/admin/reception`, khi dữ liệu hàng đợi hôm nay tải xong, thì đầu trang hiển thị thanh KPI tổng hợp theo bộ lọc hiện tại (Tổng phòng/ca đang mở, Đang chờ, Đang khám, Đã khám, Chờ quá lâu) và mỗi thẻ phòng/bác sĩ làm nổi bật bệnh nhân kế tiếp cần gọi (bệnh nhân `CHECKED_IN` có `queueNumber` nhỏ nhất trong ca).
- **AC-02 (Luồng chính — Di chuyển Lên / Xuống 1 bậc):** Với điều kiện một ca bác sĩ có ít nhất 2 bệnh nhân đang chờ (`CHECKED_IN`), khi Lễ tân bấm nút **Lên** (hoặc **Xuống**) trên một bệnh nhân đang chờ, thì hệ thống hoán đổi `queueNumber` của bệnh nhân đó với bệnh nhân `CHECKED_IN` liền kề phía trên (hoặc phía dưới) trong cùng ca, cập nhật danh sách hàng đợi ngay lập tức và giữ nguyên STT của các lượt không liên quan.
- **AC-03 (Luồng chính — Đôn ưu tiên lên đầu hàng chờ):** Với điều kiện một bệnh nhân đang ở trạng thái `CHECKED_IN` và không phải là người đầu tiên trong danh sách đang chờ của ca, khi Lễ tân bấm nút **Ưu tiên** (Đôn lên đầu), thì bệnh nhân đó nhận `queueNumber` nhỏ nhất trong nhóm các bệnh nhân `CHECKED_IN` của ca, còn các bệnh nhân `CHECKED_IN` đứng trước đó tự động dồn xuống theo đúng thứ tự tương đối ban đầu.
- **AC-04 (Luồng chính — Chọn / nhập vị trí STT đích cụ thể):** Với điều kiện một bệnh nhân đang ở trạng thái `CHECKED_IN`, khi Lễ tân mở thao tác **Đổi STT** và chọn/nhập một `queueNumber` đích thuộc tập các STT đang chờ (`CHECKED_IN`) của cùng ca, thì bệnh nhân được chèn vào đúng `queueNumber` đích đó, và các bệnh nhân `CHECKED_IN` nằm giữa vị trí cũ và vị trí mới tự động dịch chuyển 1 vị trí để bảo toàn tập STT không trùng lặp.
- **AC-05 (Luồng chính — Đồng bộ hệ thống & không gửi thông báo bệnh nhân):** Với điều kiện Lễ tân thay đổi STT thành công, khi kiểm tra dữ liệu hệ thống, thì `appointment.queue_number` được lưu bền vững trong CSDL (đồng bộ với mọi màn hình đọc hàng đợi của Lễ tân và Bác sĩ), phiếu In STT hiển thị STT mới, và hệ thống **không** tạo bản ghi thông báo In-App gửi cho bệnh nhân.
- **AC-06 (Trường hợp biên — Bảo vệ trạng thái không được đổi STT):** Với điều kiện một lượt khám không ở trạng thái `CHECKED_IN` (ví dụ `IN_PROGRESS`, `DONE`, `BOOKED`, `CANCELLED`, `NO_SHOW`) hoặc thuộc ngày khác hôm nay, khi Lễ tân xem giao diện hoặc gọi API đổi STT, thì giao diện ẩn/vô hiệu hóa nút điều chỉnh STT và backend từ chối với mã lỗi `400` / `409` kèm thông báo tiếng Việt rõ ràng; các STT của lượt `IN_PROGRESS` và `DONE` không bao giờ bị dịch chuyển.
- **AC-07 (Trường hợp biên — Nút biên đầu/cuối hàng chờ):** Với điều kiện bệnh nhân `CHECKED_IN` đang đứng đầu nhóm chờ (hoặc đứng cuối nhóm chờ), khi hiển thị trên giao diện, thì nút **Lên** và **Ưu tiên** bị vô hiệu hóa ở người đầu nhóm chờ, nút **Xuống** bị vô hiệu hóa ở người cuối nhóm chờ; nếu ca chỉ có 1 bệnh nhân `CHECKED_IN` thì vô hiệu hóa toàn bộ thao tác đổi STT.
- **AC-08 (Trường hợp biên — Vị trí đích không hợp lệ hoặc trùng vị trí hiện tại):** Với điều kiện Lễ tân gửi yêu cầu đổi sang STT không tồn tại trong danh sách STT đang chờ của ca (ví dụ STT của người đã khám/đang khám, số ≤ 0, số vượt quá phạm vi đang chờ), khi backend xử lý, thì hệ thống từ chối bằng lỗi `400` kèm thông báo tiếng Việt; nếu STT đích bằng đúng STT hiện tại thì không thay đổi dữ liệu và trả thành công (idempotent).
- **AC-09 (Trường hợp biên — Ràng buộc duy nhất & thao tác đồng thời):** Với điều kiện bảng `appointment` có ràng buộc duy nhất `(shift_id, queue_number)` (`uq_appointment_shift_queue`), khi dịch chuyển nhiều bệnh nhân cùng lúc hoặc có 2 lễ tân thao tác đồng thời trên cùng 1 ca, thì backend khóa hàng/ca khám trong transaction và cập nhật an toàn không gây lỗi vi phạm unique constraint.
- **AC-10 (Trường hợp biên — Phân quyền):** Với điều kiện người dùng không có vai trò `RECEPTIONIST` hoặc `ADMIN` (ví dụ `PATIENT`, `DOCTOR`, `PHARMACIST`), khi gọi API đổi STT của lễ tân, thì hệ thống từ chối với mã `403 Forbidden`.

## 4. Ảnh hưởng liên Capability (Flow C — Modify)

- **Capability đang sửa:** `booking` (Hàng đợi phòng khám & điều phối tiếp đón của Lễ tân).
- **Các capability có thể bị ảnh hưởng:**
  - `emr`: đọc `appointment.queue_number` để hiển thị STT lượt khám trên hồ sơ khám bệnh (`EmrService.detail`). Việc chỉ cho phép đổi STT khi `status = CHECKED_IN` (chưa khám, chưa tạo/ký bệnh án) đảm bảo không làm sai lệch bệnh án đã khám.
  - `booking` (các màn khác của Lễ tân & Bệnh nhân): Tab Tiếp đón hôm nay (`TodayCheckInTab`), In phiếu STT (`QueueTicketModal`), và danh sách lịch hẹn đọc trực tiếp `appointment.queue_number` nên tự động hiển thị STT mới sau khi làm mới dữ liệu.
- **Blast radius code-level:**
  - `backend/src/main/java/vn/medischedule/booking/repository/AppointmentRepository.java` (`maxQueueNumber`, `findQueueRows`, `findReceptionRows`)
  - `backend/src/main/java/vn/medischedule/booking/service/AppointmentService.java` (`checkIn`, `walkIn`, `reassignDoctor`, `clinicQueue`)
  - `backend/src/main/java/vn/medischedule/booking/web/ReceptionController.java`
  - `web/src/features/admin/reception/ClinicQueueTab.tsx`, `api.ts`, `reception.css`
- **Đề xuất phạm vi kiểm thử hồi quy cho QA:** Kiểm thử check-in cấp STT mới, tiếp nhận walk-in cấp STT mới, đổi bác sĩ cấp STT mới ở ca đích, hủy lượt khám sau khi đổi STT, in phiếu STT sau khi đổi STT, và xác nhận `maxQueueNumber` không bị trùng khi check-in thêm bệnh nhân sau khi đã đảo thứ tự.

## 5. Giả định

- **GĐ-01:** Tập hợp các số STT hợp lệ để hoán đổi/chèn chỉ bao gồm chính các `queue_number` hiện đang được giữ bởi các bệnh nhân `CHECKED_IN` trong cùng ca bác sĩ (ví dụ: ca có `#1` Đã khám, `#2` Đang khám, `#3, #4, #5` Đang chờ → khi đôn `#5` lên đầu hàng chờ thì `#5` nhận `#3`, `#3` dồn thành `#4`, `#4` dồn thành `#5`; `#1` và `#2` giữ nguyên tuyệt đối) — áp dụng cho **AC-02, AC-03, AC-04, AC-06**. Nếu sai (ví dụ muốn cho nhập số tùy ý lớn hơn `max` tạo lỗ hổng STT) thì phải sửa quy tắc kiểm tra ở `AC-04`, `AC-08` và logic dồn STT ở backend.
- **GĐ-02:** Thứ tự hiển thị hàng đợi cho Bác sĩ (và Lễ tân) luôn sắp xếp theo `queue_number ASC` trong từng ca; vì vậy cập nhật `appointment.queue_number` trên hệ thống là đủ để Bác sĩ biết gọi số tiếp theo mà không cần thêm cột/bảng ưu tiên mới — áp dụng cho **US-05, AC-05**. Nếu sai (cần thêm màn hình riêng cho role `DOCTOR` ngoài phạm vi Lễ tân) thì sẽ cần mở task riêng cho module bác sĩ.
- **GĐ-03:** Không bắt buộc nhập lý do mỗi lần đổi STT để lễ tân thao tác nhanh 1-click tại quầy — áp dụng cho **US-02, US-03, US-05**. Nếu sai (cần lưu audit log lý do đổi STT vào DB) thì cần thêm migration DB và modal nhập lý do.
