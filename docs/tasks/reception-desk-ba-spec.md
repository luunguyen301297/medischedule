# BA SPEC: Màn Lễ tân — Tiếp đón check-in, khách vãng lai, hàng đợi và xử lý yêu cầu đặt bác sĩ

- **Trạng thái:** Đã phê duyệt (Status: Approved)
- **Độ phức tạp:** Lớn
- **Domain:** booking (tiếp đón, check-in, hàng đợi, yêu cầu bác sĩ)

## 1. Tổng quan & Mục tiêu

Hiện tại lễ tân và quản trị viên đã tạo và quản lý được lịch hẹn ở menu **Lịch hẹn** (`/admin/bookings`), nhưng menu **Lễ tân** (`/admin/reception`) vẫn đang để trống ("Đang phát triển"). Khi bệnh nhân tới quầy, lễ tân chưa thể check-in cấp số thứ tự, chưa tiếp nhận được khách vãng lai không hẹn trước, chưa theo dõi được hàng đợi chờ khám theo từng phòng/bác sĩ và chưa xử lý được các yêu cầu đặt bác sĩ chờ xếp ca gửi từ trang chủ.

Tính năng này xây dựng màn làm việc hằng ngày tại quầy **Lễ tân** (`/admin/reception`) với 3 khu chức năng (tab):

1. **Tiếp đón hôm nay:** Tra cứu lịch hẹn trong ngày để check-in cấp số thứ tự (kèm xếp bác sĩ + giờ cho lịch chưa chỉ định), cập nhật nhanh thông tin hành chính/BHYT/dị ứng của bệnh nhân, tiếp nhận khách vãng lai và đánh dấu khách không đến.
2. **Hàng đợi phòng khám:** Xem trực quan danh sách chờ và trạng thái khám theo từng ca bác sĩ/phòng khám, cảnh báo bệnh nhân chờ quá lâu và hỗ trợ đổi bác sĩ cho bệnh nhân đang chờ khám. Các trạng thái thuộc thao tác của bác sĩ (`Đang khám`, `Đã khám`) chỉ hiển thị để xem, chờ luồng Bác sĩ hoàn thiện để tránh xung đột.
3. **Yêu cầu đặt bác sĩ:** Xem danh sách yêu cầu đặt bác sĩ từ trang chủ đang chờ xếp ca, xếp thành lịch hẹn chính thức khi bác sĩ đã có ca trực hoặc từ chối yêu cầu.

Ngoài phạm vi: bác sĩ bấm gọi khám / kết thúc khám, lập bệnh án, thu tiền / hóa đơn, đổi ngày hẹn sang ngày khác, và gộp hai hồ sơ bệnh nhân trùng (do gộp hồ sơ cần đồng bộ thêm hóa đơn, kế hoạch chăm sóc và phân tích AI của các module chưa triển khai).

## 2. Danh sách User Stories

- **US-01:** Với vai trò là lễ tân hoặc quản trị viên, tôi muốn mở trang Lễ tân và xem ngay danh sách lịch hẹn của hôm nay cùng số lượng chờ ở từng tab, để xử lý nhanh khách tới quầy.
- **US-02:** Với vai trò là lễ tân hoặc quản trị viên, tôi muốn check-in cho khách đã đặt lịch hôm nay (kể cả lịch chưa chỉ định bác sĩ) và cấp số thứ tự theo ca bác sĩ, để đưa khách vào hàng đợi phòng khám.
- **US-03:** Với vai trò là lễ tân hoặc quản trị viên, tôi muốn tiếp nhận khách vãng lai đến trực tiếp không hẹn trước vào thẳng hàng đợi của một bác sĩ đang trực, để khách được khám trong ca mà không chiếm mất các ô giờ hẹn online.
- **US-04:** Với vai trò là lễ tân hoặc quản trị viên, tôi muốn kiểm tra và bổ sung nhanh CCCD, thẻ BHYT, địa chỉ và ghi chú dị ứng của bệnh nhân ngay lúc tiếp đón, để hồ sơ đầy đủ trước khi bác sĩ khám.
- **US-05:** Với vai trò là lễ tân hoặc quản trị viên, tôi muốn đánh dấu "Không đến" cho lịch hẹn hôm nay mà khách bỏ hẹn, để ghi nhận lịch sử vắng mặt của số điện thoại đó.
- **US-06:** Với vai trò là lễ tân hoặc quản trị viên, tôi muốn xem bảng hàng đợi theo từng bác sĩ và phòng khám trong ngày kèm cảnh báo người chờ quá lâu, để chủ động giải thích và điều phối khách tại sảnh.
- **US-07:** Với vai trò là lễ tân hoặc quản trị viên, tôi muốn đổi bác sĩ khác cùng buổi cho bệnh nhân đã check-in nhưng chưa vào khám, để giảm tải khi một phòng khám bị ùn ứ hoặc bác sĩ bận đột xuất.
- **US-08:** Với vai trò là lễ tân hoặc quản trị viên, tôi muốn duyệt yêu cầu đặt bác sĩ chờ xếp ca thành lịch hẹn thật (khi bác sĩ đã có lịch trực) hoặc từ chối kèm lý do, để phản hồi các yêu cầu khách gửi từ trang chủ.

## 3. Tiêu chí nghiệm thu (BDD)

### Truy cập, bố cục và phân quyền

- **AC-01 (Luồng chính):** Với điều kiện người dùng có vai trò lễ tân hoặc quản trị viên đã đăng nhập, khi bấm menu "Lễ tân" (`/admin/reception`), thì mở trang Lễ tân gồm 3 tab: "Tiếp đón hôm nay", "Hàng đợi phòng khám" và "Yêu cầu đặt bác sĩ"; tab thứ 3 có huy hiệu đếm tổng số yêu cầu trạng thái "Chờ xếp ca" có ngày mong muốn từ hôm nay trở đi, tự động cập nhật ngay sau mỗi thao tác xếp lịch hoặc từ chối.
- **AC-02 (Phân quyền):** Với điều kiện người dùng có vai trò bác sĩ, dược sĩ hoặc bệnh nhân, khi truy cập đường dẫn `/admin/reception` hoặc gọi bất kỳ API tiếp đón, hàng đợi hay xử lý yêu cầu bác sĩ nào của lễ tân, thì bị từ chối quyền truy cập.

### Tab 1: Tiếp đón hôm nay & Check-in lịch hẹn

- **AC-03 (Luồng chính):** Với điều kiện đang ở tab "Tiếp đón hôm nay", khi trang tải xong, thì hiển thị danh sách lượt khám của ngày hôm nay (kèm nhãn cảnh báo nổi bật "Dị ứng: ..." ngay cạnh tên bệnh nhân nếu hồ sơ có ghi chú dị ứng), cho phép lọc theo buổi làm việc, bác sĩ, trạng thái và tìm kiếm theo họ tên, SĐT hoặc mã lịch.
- **AC-04 (Luồng chính):** Với điều kiện lịch hẹn hôm nay đang ở trạng thái "Đã đặt" và đã có sẵn bác sĩ cùng giờ hẹn, khi lễ tân bấm "Check-in", kiểm tra hồ sơ bệnh nhân và xác nhận, thì lịch chuyển sang "Đã check-in", lưu thời điểm check-in, cấp số thứ tự tăng dần từ 1 trong ca khám của bác sĩ đó (`MAX(queue_number) + 1`) và hiện thông báo rõ số thứ tự cùng phòng khám.
- **AC-05 (Luồng chính):** Với điều kiện lịch hẹn hôm nay đang ở trạng thái "Đã đặt" nhưng chưa có bác sĩ ("Chờ xếp bác sĩ"), khi lễ tân bấm "Check-in", thì hộp thoại yêu cầu chọn một bác sĩ đang trực buổi đó (mặc định lọc theo chuyên khoa khách chọn nhưng cho phép đổi khoa) và chọn một ô giờ còn trống trong ca của bác sĩ; khi xác nhận, hệ thống gán bác sĩ, ca khám, phòng khám, giờ hẹn (không tính là khách chỉ định bác sĩ), chuyển sang "Đã check-in" và cấp số thứ tự trong ca.
- **AC-06 (Trường hợp biên):** Với điều kiện lịch hẹn không phải của ngày hôm nay, hoặc không ở trạng thái "Đã đặt" (kể cả đã đánh dấu "Không đến" hoặc "Đã hủy"), hoặc buổi làm việc của lịch đó trong hôm nay đã kết thúc, khi lễ tân gọi thao tác check-in, thì hệ thống từ chối và báo rõ lý do tiếng Việt (khách trễ sau khi bị đánh dấu "Không đến" muốn khám sẽ tiếp nhận theo luồng vãng lai).
- **AC-07 (Trường hợp biên):** Với điều kiện hai lễ tân cùng lúc check-in hai lịch chưa chỉ định vào cùng một ô giờ trống của một bác sĩ, khi xác nhận, thì chỉ một người thành công; người còn lại nhận thông báo giờ vừa có người chọn và danh sách giờ trống được tải lại.
- **AC-08 (Trường hợp biên):** Với điều kiện hai lễ tân cùng lúc check-in cho hai bệnh nhân vào cùng một ca của một bác sĩ, khi lưu thành công, thì hai bệnh nhân nhận hai số thứ tự liên tiếp khác nhau, không bao giờ trùng số thứ tự trong cùng một ca khám.

### Tiếp nhận khách vãng lai (Walk-in) & Cập nhật hồ sơ tại quầy

- **AC-09 (Luồng chính):** Với điều kiện khách đến trực tiếp trong ngày không đặt trước, khi lễ tân bấm "Tiếp nhận vãng lai", chọn buổi làm việc chưa kết thúc của hôm nay và chọn bác sĩ đang trực buổi đó, thì hộp thoại hiện số người đang chờ khám của bác sĩ và hiện cảnh báo vàng nếu ca trực còn không quá 30 phút hoặc tổng lượt trong ca đã chạm/vượt trần `max_patients`; khi nhập SĐT, chọn đúng hồ sơ người đi khám trong danh sách khớp SĐT (hoặc chọn "Người khác — tạo hồ sơ mới", tuyệt đối không tự ghi đè hồ sơ cũ) rồi xác nhận, hệ thống tạo lượt khám kênh "Tại quầy" ở ngay trạng thái "Đã check-in", cấp số thứ tự tiếp theo mà không khóa ô giờ hẹn online nào.
- **AC-10 (Trường hợp biên):** Với điều kiện khách vãng lai có SĐT đã có từ 2 lịch "Đã đặt" trở lên, khi tiếp nhận vãng lai trực tiếp tại quầy, thì hệ thống vẫn cho phép tạo lượt khám vãng lai (giới hạn lịch chờ theo SĐT chỉ áp cho lịch đặt trước trạng thái "Đã đặt").
- **AC-11 (Luồng chính):** Với điều kiện lễ tân đang mở hộp thoại Check-in, Tiếp nhận vãng lai hoặc bấm "Hồ sơ" trên dòng bệnh nhân, khi nhập hoặc sửa họ tên, ngày sinh, giới tính, số CCCD (12 số), địa chỉ, số thẻ BHYT (10 hoặc 15 ký tự chữ-số), hạn thẻ BHYT, mức hưởng BHYT (tùy chọn: để trống hoặc chọn 80, 95, 100%) và ghi chú dị ứng rồi lưu, thì hồ sơ bệnh nhân được cập nhật ngay; nếu hạn thẻ BHYT nhỏ hơn ngày hôm nay thì hiển thị nhãn cảnh báo "Thẻ BHYT đã hết hạn".
- **AC-12 (Trường hợp biên):** Với điều kiện lễ tân nhập số CCCD đã thuộc về một hồ sơ bệnh nhân khác, sai định dạng CCCD/mã thẻ BHYT hoặc nhập mức hưởng BHYT khác 80/95/100, khi lưu, thì báo lỗi tiếng Việt tương ứng và không lưu đè.

### Đánh dấu Không đến (No-show) & Hủy khi khách xin về

- **AC-13 (Luồng chính):** Với điều kiện lịch hẹn của hôm nay vẫn ở trạng thái "Đã đặt" và thời điểm hiện tại đã tới hoặc qua giờ hẹn `start_at` (hoặc đã tới giờ bắt đầu buổi làm việc đối với lịch chưa xếp giờ), khi lễ tân bấm "Không đến" và xác nhận, thì lịch chuyển sang trạng thái "Không đến".
- **AC-14 (Trường hợp biên):** Với điều kiện lịch hẹn chưa tới giờ hẹn `start_at` (hoặc buổi khám chưa bắt đầu đối với lịch chưa xếp giờ), hoặc lịch không ở trạng thái "Đã đặt", khi gọi thao tác đánh dấu "Không đến", thì hệ thống từ chối (khách báo hủy sớm trước giờ hẹn dùng chức năng Hủy lịch để không bị tính lỗi vắng mặt).
- **AC-15 (Luồng chính — Khách xin về sau khi check-in):** Với điều kiện bệnh nhân đang ở trạng thái "Đã check-in" (chưa vào khám) nhưng có việc bận hoặc chờ lâu xin về, khi lễ tân bấm "Hủy lượt khám", nhập lý do bắt buộc (1–255 ký tự) và xác nhận, thì lượt khám chuyển sang "Đã hủy", lưu lý do hủy, rút khỏi hàng đợi chờ khám và giải phóng ô giờ hẹn (nếu có).

### Tab 2: Hàng đợi phòng khám & Đổi bác sĩ

- **AC-16 (Luồng chính):** Với điều kiện có bệnh nhân trong ca hôm nay, khi mở tab "Hàng đợi phòng khám" (lọc theo buổi làm việc hoặc chuyên khoa), thì hiển thị danh sách các ca khám bác sĩ kèm tên phòng, số lượng đang chờ / đang khám / đã khám; trong mỗi ca, danh sách bệnh nhân sắp theo số thứ tự tăng dần, hiển thị số thứ tự, họ tên, mã bệnh nhân, nhãn cảnh báo "Dị ứng: ..." (nếu có), kênh khám, giờ check-in, số phút đã chờ (tính nhất quán theo giờ máy chủ `Asia/Ho_Chi_Minh`) và trạng thái hiện tại.
- **AC-17 (Luồng chính):** Với điều kiện một bệnh nhân đang ở trạng thái "Đã check-in" có số phút đã chờ tính theo giờ máy chủ vượt quá ngưỡng cài đặt `queue.wait_warning_minutes` (mặc định 30 phút), khi xem trên bảng hàng đợi, thì dòng bệnh nhân đó hiện nhãn cảnh báo chờ lâu kèm số phút đã chờ.
- **AC-18 (Luồng chính):** Với điều kiện các trạng thái "Đang khám" và "Đã khám" thuộc quyền thao tác của bác sĩ, khi lễ tân hoặc quản trị viên xem tab "Hàng đợi phòng khám", thì chỉ xem trạng thái trực quan của các ca này, không hiển thị nút "Gọi khám" hay "Hoàn tất khám".
- **AC-19 (Luồng chính):** Với điều kiện bệnh nhân đang ở trạng thái "Đã check-in" (chưa vào khám), khi lễ tân bấm "Đổi bác sĩ", chọn một bác sĩ khác đang trực cùng buổi hôm nay (bắt buộc chọn một ô giờ còn trống của bác sĩ mới nếu lượt khám gốc không phải kênh "Tại quầy"; kênh "Tại quầy" chuyển thẳng không cần chọn giờ) và xác nhận, thì lượt khám chuyển sang ca và phòng của bác sĩ mới, nhận số thứ tự mới bằng `MAX(queue_number của ca bác sĩ mới) + 1`, và ô giờ cũ ở bác sĩ cũ (nếu có) được giải phóng.
- **AC-20 (Trường hợp biên):** Với điều kiện bệnh nhân không còn ở trạng thái "Đã check-in" (đã sang "Đang khám", "Đã khám", "Đã hủy"), hoặc bác sĩ đích trùng bác sĩ hiện tại / không trực buổi đó / khoa chưa có phòng hoạt động, khi xem trên hàng đợi hoặc gọi API đổi bác sĩ, thì không cho phép đổi và báo rõ lý do.

### Tab 3: Xử lý yêu cầu đặt bác sĩ (`doctor_request`)

- **AC-21 (Luồng chính):** Với điều kiện có yêu cầu đặt bác sĩ từ trang chủ, khi mở tab "Yêu cầu đặt bác sĩ", thì mặc định lọc trạng thái "Chờ xếp ca", hiển thị: họ tên, SĐT, bác sĩ mong muốn, chuyên khoa, ngày và buổi mong muốn, triệu chứng, thời điểm gửi (nếu đã từ chối thì hiện lý do từ chối).
- **AC-22 (Luồng chính):** Với điều kiện yêu cầu đang "Chờ xếp ca", khi lễ tân mở hộp thoại "Xếp lịch", hệ thống điền mặc định ngày, buổi và bác sĩ khách yêu cầu nhưng cho phép lễ tân đổi sang ngày/buổi khác (trong 7 ngày tới) hoặc đổi sang bác sĩ khác đang trực (khi khách đã đồng ý qua điện thoại), chọn một ô giờ trống, chọn đúng hồ sơ bệnh nhân theo SĐT (hoặc tạo hồ sơ mới, không tự ghi đè hồ sơ cũ) rồi xác nhận, thì tạo lịch hẹn chính thức (trạng thái "Đã đặt", kênh "Nhân viên đặt", đánh dấu chỉ định bác sĩ) và chuyển yêu cầu sang "Đã xếp ca"; nếu lịch hẹn đó bị hủy về sau, yêu cầu vẫn giữ nguyên trạng thái "Đã xếp ca".
- **AC-23 (Trường hợp biên):** Với điều kiện ngày chọn đã qua, bác sĩ được chọn chưa phân ca vào buổi đó, ô giờ vừa bị đặt mất hoặc SĐT khách đã chạm trần lịch chờ `booking.max_pending_per_phone`, khi lễ tân bấm xác nhận "Xếp lịch", thì hệ thống chặn lại và hiện thông báo tiếng Việt cụ thể.
- **AC-24 (Luồng chính):** Với điều kiện yêu cầu đang "Chờ xếp ca", khi lễ tân bấm "Từ chối", nhập lý do từ chối (bắt buộc, 1–255 ký tự) và xác nhận, thì yêu cầu chuyển sang trạng thái "Từ chối" và lưu lại lý do; để trống lý do thì báo lỗi tại ô nhập.

## 4. Ảnh hưởng liên Capability

Domain chưa khởi tạo KB; phân tích ảnh hưởng trực tiếp trong mã nguồn:

- **Capability đang sửa:** `booking` (check-in, walk-in, hàng đợi, xử lý `doctor_request`), `patient` (cập nhật hồ sơ tại quầy), `schedule` (lấy/tạo ca khám khi check-in hoặc walk-in).
- **Blast radius code-level:**
  - `AppointmentService`, `AppointmentRepository` (`backend/.../booking`): mở rộng thêm hành vi check-in, walk-in, đổi bác sĩ, đánh dấu `NO_SHOW` và truy vấn hàng đợi; giữ nguyên các hàm `list`, `slots`, `createByStaff`, `cancel` đang phục vụ `/admin/bookings`.
  - `DoctorRequestService`, `DoctorRequestRepository` (`backend/.../booking`): thêm danh sách cho lễ tân, duyệt thành lịch hẹn và từ chối; giữ nguyên `createForGuest` và `createForPatient` ở trang chủ.
  - `PatientService` (`backend/.../patient`): thêm hàm lễ tân cập nhật thông tin hành chính/BHYT/dị ứng mà không làm ảnh hưởng `ownerUserId`.
  - `AdminRoutes.tsx` (`web/src/features/admin`): thay `ComingSoonPage` ở path `reception` bằng trang `ReceptionPage` mới trong `features/admin/reception/`, hoàn toàn tách biệt với `doctor` và `pharmacy` để không gây xung đột nhánh.
- **Đề xuất phạm vi kiểm thử hồi quy cho QA:** Màn Lịch hẹn (`/admin/bookings`: đặt lịch hộ có/không bác sĩ, hủy lịch), gửi yêu cầu đặt bác sĩ trên trang chủ, quản lý hồ sơ bệnh nhân của Admin (`/admin/patients`).

## 5. Giả định

- **GĐ-01:** Khách vãng lai (`WALK_IN`) không bị chặn bởi trần `max_patients` theo slot của ca (vì không chiếm ô giờ hẹn online), bác sĩ còn trong ca trực là lễ tân tiếp nhận được — áp dụng cho AC-09. Nếu phòng khám muốn khóa cứng trần khách vãng lai thì bổ sung cấu hình sau.
- **GĐ-02:** Khi lịch hẹn "Chưa chỉ định bác sĩ" được lễ tân gán bác sĩ lúc check-in tại quầy, cờ `designated` vẫn là `false` (vì phòng khám tự phân bổ, khách không yêu cầu đích danh nên không tính phụ phí chỉ định) — áp dụng cho AC-05. Nếu sai thì đổi cờ khi gán.
- **GĐ-03:** Đổi bác sĩ ở hàng đợi (AC-18) chỉ đổi sang bác sĩ khác trực **cùng ngày hôm nay và cùng buổi làm việc**; nếu khách muốn dời sang buổi khác hoặc ngày khác thì hủy lịch cũ và đặt lịch mới — áp dụng cho AC-18.
- **GĐ-04:** Khi từ chối yêu cầu đặt bác sĩ (AC-23), bắt buộc nhập lý do ngắn gọn (1–255 ký tự) để lưu lại lịch sử tra cứu khi khách hỏi — áp dụng cho AC-23. Nếu không muốn lưu lý do trên bảng `doctor_request` thì bỏ cột lý do từ chối.
- **GĐ-05:** Chức năng gộp hai hồ sơ bệnh nhân trùng (`mergedInto`) chưa đưa vào task này vì cần cập nhật khóa ngoại đồng bộ trên `invoice`, `care_plan` và `ai_analysis` của các module chưa triển khai — áp dụng cho phạm vi mục 1 và US-04.
