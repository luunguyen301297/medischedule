# BA SPEC: Module Dược sĩ — Cấp phát, tồn kho và bán thuốc

- **Trạng thái:** Nháp
- **Độ phức tạp:** Lớn
- **Domain:** Dược sĩ / nhà thuốc

## 1. Tổng quan & Mục tiêu

Xây dựng khu làm việc cho vai trò Dược sĩ trên web, gồm đăng nhập quầy dược, cấp phát thuốc theo đơn đã ký, quản lý nhập kho và tồn kho theo lô/hạn dùng, xử lý đề xuất thay thế thuốc chờ bác sĩ duyệt, xem lịch sử cấp phát và bán thuốc không kê đơn.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là dược sĩ hoặc quản trị viên, tôi muốn đăng nhập và mở khu Dược sĩ, để truy cập đúng các chức năng thuộc quầy thuốc.
- **US-02:** Với vai trò là dược sĩ, tôi muốn tìm và mở đơn thuốc đã ký theo mã đơn hoặc thông tin bệnh nhân, để chuẩn bị cấp phát đúng đơn.
- **US-03:** Với vai trò là dược sĩ, tôi muốn hệ thống kiểm tra đủ tồn kho trước khi cấp phát, để không phát thuốc vượt số lượng còn lại.
- **US-04:** Với vai trò là dược sĩ, tôi muốn xuất kho theo lô hết hạn gần nhất trước, để tuân thủ FEFO và tránh cấp thuốc sắp hết hạn nếu không cần thiết.
- **US-05:** Với vai trò là dược sĩ, tôi muốn đề xuất thuốc thay thế khi thuốc trong đơn không còn hàng, để bác sĩ duyệt trước khi thay đổi đơn.
- **US-06:** Với vai trò là dược sĩ, tôi muốn đánh dấu đơn đã cấp phát chỉ một lần, để ngăn phát thuốc trùng cho cùng một đơn.
- **US-07:** Với vai trò là dược sĩ, tôi muốn nhập thuốc theo lô, ghi số lô/hạn dùng/giá nhập/nhà cung cấp, để theo dõi tồn kho chính xác.
- **US-08:** Với vai trò là dược sĩ, tôi muốn kiểm kê kho và điều chỉnh chênh lệch, để số lượng thực tế khớp số lượng hệ thống.
- **US-09:** Với vai trò là dược sĩ, tôi muốn xem thuốc sắp hết hạn hoặc tồn kho dưới ngưỡng tối thiểu, để xử lý cảnh báo kịp thời.
- **US-10:** Với vai trò là dược sĩ, tôi muốn hủy lô đã hết hạn hoặc lập đề nghị mua hàng, để quản lý tồn kho an toàn.
- **US-11:** Với vai trò là dược sĩ, tôi muốn bán thuốc không kê đơn, xuất kho theo lô và tạo dữ liệu hóa đơn, để hỗ trợ nhà thuốc bán lẻ.
- **US-12:** Với vai trò là dược sĩ, tôi muốn xem lịch sử các đơn đã cấp phát, để tra cứu và đối soát công việc.

## 3. Tiêu chí nghiệm thu (BDD)

- **AC-01 (Luồng chính):** Với điều kiện dược sĩ đã đăng nhập bằng tài khoản có vai trò `PHARMACIST`, khi truy cập `/admin/pharmacy`, thì hệ thống mở khu Dược sĩ và chỉ hiển thị chức năng dược sĩ.
- **AC-02 (Phân quyền):** Với điều kiện người dùng là lễ tân, bác sĩ hoặc bệnh nhân, khi truy cập `/admin/pharmacy` hoặc gọi API Dược sĩ, thì hệ thống từ chối truy cập.
- **AC-03 (Luồng chính):** Với điều kiện đơn thuốc đang ở trạng thái `SIGNED` và chưa cấp phát, khi dược sĩ mở đơn, thì hệ thống hiển thị bệnh nhân, lượt khám, danh sách thuốc, liều dùng, số ngày và tồn kho khả dụng.
- **AC-04 (Luồng chính):** Với điều kiện tồn kho của toàn bộ dòng thuốc trong đơn đều đủ, khi dược sĩ xác nhận cấp phát, thì hệ thống trừ tồn theo thứ tự lô hết hạn gần nhất trước, cập nhật đơn sang `DISPENSED`, lưu dược sĩ cấp và thời điểm cấp phát.
- **AC-05 (Trường hợp biên):** Với điều kiện một hoặc nhiều dòng thuốc không đủ tồn kho, khi dược sĩ xác nhận, thì hệ thống không thay đổi tồn kho và trạng thái đơn; hệ thống báo rõ thuốc thiếu cùng số lượng còn thiếu.
- **AC-06 (Luồng chính):** Với điều kiện thuốc trong đơn hết hàng hoặc thiếu, khi dược sĩ chọn thuốc thay thế hợp lệ, thì hệ thống lưu đề xuất trong dòng đơn với trạng thái `PENDING` và không tự sửa dòng kê đơn gốc.
- **AC-07 (Luồng chính):** Với điều kiện đề xuất thay thế đang `PENDING`, khi bác sĩ duyệt hoặc từ chối, thì hệ thống cập nhật trạng thái tương ứng; chỉ khi `APPROVED` mới được dùng để cấp phát thay thuốc gốc.
- **AC-08 (Trường hợp biên):** Với điều kiện đơn đã ở trạng thái `DISPENSED`, khi dược sĩ hoặc người khác bấm cấp phát lại, thì hệ thống từ chối để tránh cấp trùng.
- **AC-09 (Luồng chính):** Với điều kiện dược sĩ nhập thông tin thuốc, số lô, hạn dùng, số lượng, giá nhập và nhà cung cấp hợp lệ, khi xác nhận nhập kho, thì hệ thống tạo hoặc cập nhật lô đúng quy tắc và ghi thời điểm nhận hàng.
- **AC-10 (Trường hợp biên):** Với điều kiện số lô đã tồn tại cho cùng thuốc hoặc hạn dùng đã qua, khi dược sĩ nhập kho, thì hệ thống báo lỗi và không tạo dữ liệu trùng hoặc không hợp lệ.
- **AC-11 (Luồng chính):** Với điều kiện dược sĩ mở kiểm kê một thuốc hoặc lô, khi nhập số lượng thực tế và xác nhận, thì hệ thống ghi điều chỉnh chênh lệch và cập nhật tồn kho hệ thống.
- **AC-12 (Trường hợp biên):** Với điều kiện điều chỉnh làm tồn kho âm, khi dược sĩ xác nhận, thì hệ thống chặn thao tác và không thay đổi tồn kho.
- **AC-13 (Luồng chính):** Với điều kiện tồn kho của thuốc bằng hoặc thấp hơn `min_stock`, hoặc lô hết hạn trong khoảng cảnh báo, khi dược sĩ xem khu tồn kho, thì hệ thống hiển thị cảnh báo tương ứng.
- **AC-14 (Luồng chính):** Với điều kiện một lô đã hết hạn, khi dược sĩ xác nhận hủy lô, thì hệ thống đưa lô về số lượng 0 hoặc đánh dấu không dùng và ghi lịch sử thay đổi.
- **AC-15 (Luồng chính):** Với điều kiện dược sĩ tạo đề nghị mua hàng với thuốc và số lượng dự kiến, khi xác nhận, thì hệ thống lưu đề nghị để quản trị hoặc bộ phận mua hàng xử lý.
- **AC-16 (Luồng chính):** Với điều kiện bán thuốc không kê đơn được phòng khám bật, khi dược sĩ chọn thuốc và số lượng còn đủ, thì hệ thống xuất kho FEFO và tạo dữ liệu hóa đơn cho thu ngân xử lý thanh toán.
- **AC-17 (Trường hợp biên):** Với điều kiện bán thuốc không kê đơn nhưng tồn kho không đủ, khi dược sĩ xác nhận, thì hệ thống không trừ kho và không tạo hóa đơn.
- **AC-18 (Luồng chính):** Với điều kiện dược sĩ xem lịch sử cấp phát, khi lọc theo ngày, mã đơn hoặc trạng thái, thì hệ thống chỉ trả đúng dữ liệu cấp phát dược sĩ được phép xem.

## 4. Ảnh hưởng liên Capability

- **Capability đang sửa:** `pharmacy`.
- **Các capability có thể bị ảnh hưởng:**
  - `emr`: đơn thuốc được tạo từ bệnh án và trạng thái cấp phát thuộc lượt khám.
  - `billing`: bán thuốc lẻ và thu tiền theo đơn cần dữ liệu hóa đơn; thu tiền thuộc quầy thu ngân.
  - `auth`: phân quyền `PHARMACIST`, `ADMIN` và chặn các vai trò khác.
  - `ai`/`notification`: không bắt buộc cho luồng cấp phát ban đầu, nhưng có thể nhận cảnh báo kho sau này.
- **Blast radius code-level:** Chưa xác định đến GATE 2 kỹ thuật; toàn bộ thay đổi nằm trong module `pharmacy`, `billing`, route dược sĩ frontend và migration mới nếu cần.
- **Đề xuất phạm vi kiểm thử hồi quy:** Đăng nhập vai trò, quyền truy cập, tạo/cấp đơn, trừ kho song song, tồn kho/lô, thay thế thuốc và hóa đơn thuốc lẻ.

## 5. Giả định

- **GĐ-01:** Thu tiền thuốc theo đơn và thuốc bán lẻ do quầy thu ngân/Lễ tân xử lý; Dược sĩ không thu tiền trong luồng DS1/DS3.
- **GĐ-02:** Dược sĩ có quyền đề xuất thay thế; bác sĩ là người duyệt thay đổi thuốc bằng luồng riêng D2.
- **GĐ-03:** Quy tắc xuất kho áp dụng FEFO: lô có hạn dùng gần nhất nhưng còn tồn kho được trừ trước.
- **GĐ-04:** Giao diện Dược sĩ đặt dưới `/admin/pharmacy` trong khu quản trị, theo vai trò `ADMIN` và `PHARMACIST`.
- **GĐ-05:** Bán thuốc không kê đơn được triển khai trong phạm vi; tạo hóa đơn có trạng thái `UNPAID`, thu ngân thanh toán sau.
- **GĐ-06:** Không tích hợp cổng đơn thuốc quốc gia thật trong MVP; lưu mã liên thông `national_rx_code` nếu dữ liệu đã có.
- **GĐ-07:** Không tự động tạo đề nghị mua hàng điện tử để gửi nhà cung cấp; chỉ lưu và hiển thị đề nghị trong hệ thống.
