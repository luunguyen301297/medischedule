# BA SPEC: Bệnh nhân tự đổi lịch hẹn

- **Trạng thái:** Đã phê duyệt (30/11/2026)
- **Độ phức tạp:** Trung bình
- **Domain:** Đặt lịch (booking)
- **Nền:** `docs/tasks/patient-history-ba-spec.md` (GĐ-06 để đổi lịch sang task này), `docs/tasks/web-booking-ba-spec.md`
  (quy tắc đặt lịch trên web), mockup khu bệnh nhân https://claude.ai/artifact/YBcGH6jfQ5L7TVNmTU3jpC (nút "Đổi lịch").

## 1. Tổng quan & Mục tiêu

Hiện bệnh nhân chỉ tự hủy được lịch; muốn đổi ngày hoặc bác sĩ phải hủy rồi đặt lại (mất mã lịch cũ) hoặc gọi phòng khám.
Task này thêm nút "Đổi lịch" trên thẻ lịch ở "Lịch hẹn của tôi": bệnh nhân chọn lại ngày, buổi và bác sĩ/chuyên khoa
giống form đặt lịch; lịch giữ nguyên mã, giờ cũ được trả lại cho người khác.

Giá trị: giảm cuộc gọi đổi lịch tới quầy, giảm lịch bỏ trống (bệnh nhân đổi thay vì không đến).

Ngoài phạm vi: đổi người khám (hồ sơ), đổi triệu chứng, chọn giờ cụ thể (vẫn tự xếp như đặt trên web), lễ tân đổi lịch hộ,
thông báo SMS/Zalo, voucher, app mobile.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn đổi ngày và buổi khám của một lịch chưa tới giờ, để đi khám
  vào lúc phù hợp mà không phải hủy rồi đặt lại.
- **US-02:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn đổi bác sĩ hoặc chuyên khoa khi đổi lịch, để khám đúng người
  hoặc đúng chuyên khoa mình cần.
- **US-03:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn biết mình còn được đổi bao nhiêu lần và đổi được đến lúc
  nào, để chủ động sắp xếp.
- **US-04:** Với vai trò là lễ tân, tôi muốn thấy lịch đã được đổi (ngày, buổi, bác sĩ mới, số lần đổi), để tiếp đón đúng.

## 3. Tiêu chí nghiệm thu (BDD)

### Điều kiện được đổi

- **AC-01 (Luồng chính):** Với điều kiện lịch ở trạng thái "Đã đặt", thuộc phạm vi tài khoản (hồ sơ của tài khoản hoặc
  lịch tài khoản đã đặt hộ — như điều kiện hủy của spec patient-history AC-18), số lần đã đổi < 2, và còn ít nhất
  `booking.cancel_before_hours` giờ (mặc định 2) trước giờ hẹn (chưa xếp giờ thì tính đầu buổi), khi xem thẻ lịch ở tab
  Sắp tới, thì có nút "Đổi lịch" cùng hàng với nút "Hủy lịch", kèm dòng "Tự đổi, hủy được đến HH:mm ngày dd/MM/yyyy" (không hiện số
  lần đổi còn lại — user chỉnh 30/11/2026).
- **AC-02 (Trường hợp biên):** Với điều kiện lịch đã đổi đủ 2 lần, khi xem thẻ lịch, thì nút "Đổi lịch" bị khóa kèm dòng
  "Đã đổi lịch 2 lần, không đổi thêm được. Muốn đổi, vui lòng hủy và đặt lịch mới."; gọi API đổi lịch thì bị từ chối.
- **AC-03 (Trường hợp biên):** Với điều kiện còn ít hơn số giờ theo cài đặt trước giờ hẹn, khi xem thẻ lịch, thì nút "Đổi
  lịch" (và "Hủy lịch") bị khóa kèm dòng "Chỉ đổi, hủy được trước giờ hẹn N giờ. Vui lòng gọi phòng khám."; gọi API thì bị từ chối.
- **AC-04 (Trường hợp biên):** Với điều kiện lịch không ở trạng thái "Đã đặt", hoặc không thuộc phạm vi tài khoản, khi gọi
  API đổi lịch, thì bị từ chối như với hủy lịch (không thuộc phạm vi: như không tồn tại; sai trạng thái: "Lịch đã thay
  đổi trạng thái, vui lòng tải lại").

### Chọn lịch mới

- **AC-05 (Luồng chính):** Với điều kiện lịch đủ điều kiện, khi bấm "Đổi lịch", thì mở hộp thoại hiện tóm tắt lịch hiện
  tại (mã lịch, người khám, ngày, buổi, giờ, bác sĩ/chuyên khoa) và các lựa chọn giống form đặt lịch: chuyên khoa, bác sĩ
  (không bắt buộc), ngày khám (dải 7 ô ngày, hôm nay → 6 ngày tới), buổi (ô buổi) — dùng lại dải ngày/ô buổi của form đặt
  lịch. Ngày của lịch hiện tại được đánh dấu; ở ngày đó buổi của lịch hiện tại bị khóa ("Lịch hiện tại"), nên không đổi
  riêng bác sĩ mà giữ nguyên ngày + buổi (user chỉnh 30/11/2026). Hộp căn giữa màn hình, nội dung tự cuộn.
- **AC-06 (Luồng chính):** Với điều kiện chọn bác sĩ, khi xác nhận đổi, thì lịch được xếp giờ trống sớm nhất của bác sĩ đó
  trong buổi đã chọn (cùng quy tắc với đặt trên web), đánh dấu chỉ định bác sĩ; hộp thoại báo thành công kèm ngày, buổi,
  giờ, bác sĩ mới.
- **AC-07 (Luồng chính):** Với điều kiện không chọn bác sĩ, khi xác nhận đổi, thì lịch thành "chưa xếp bác sĩ" ở ngày, buổi
  và chuyên khoa (nếu chọn) mới, không còn giờ hẹn và bác sĩ cũ; phòng khám xếp khi check-in.
- **AC-08 (Luồng chính):** Với điều kiện đổi thành công, khi xem lại danh sách, thì lịch giữ nguyên mã lịch, người khám,
  triệu chứng và kênh đặt; số lần đổi tăng 1; giờ cũ của bác sĩ cũ trở lại trống cho người khác đặt.
- **AC-09 (Trường hợp biên):** Với điều kiện lịch mới giống hệt lịch hiện tại (cùng ngày, buổi, bác sĩ hoặc cùng chuyên
  khoa khi không chọn bác sĩ), khi xác nhận, thì báo "Lịch mới trùng lịch hiện tại" và không tính lần đổi.
- **AC-10 (Trường hợp biên):** Với điều kiện ngày/buổi mới không hợp lệ (ngoài khoảng 7 ngày, buổi không mở, buổi hôm nay
  đã kết thúc, chuyên khoa ngừng hoạt động, bác sĩ không làm buổi đó), khi xác nhận, thì báo lỗi như form đặt lịch và
  lịch hiện tại giữ nguyên.
- **AC-11 (Trường hợp biên):** Với điều kiện bác sĩ đã kín lịch buổi mới (hoặc buổi đã đủ số khách), khi xác nhận, thì báo
  "Bác sĩ đã kín lịch buổi này…" như form đặt lịch, lịch hiện tại giữ nguyên, không tính lần đổi.
- **AC-12 (Trường hợp biên):** Với điều kiện SĐT người đặt đã có 2 lịch "Đã đặt" khác trong ngày khám mới (không tính
  chính lịch đang đổi), khi xác nhận, thì bị chặn với thông báo giới hạn theo ngày hiện có; đổi sang cùng ngày khám của
  chính lịch đó không bị chặn bởi giới hạn này.
- **AC-13 (Trường hợp biên):** Với điều kiện hai người cùng đổi/đặt vào cùng giờ trống cuối cùng của một bác sĩ, khi cả
  hai xác nhận gần như cùng lúc, thì chỉ một bên được giờ đó, bên còn lại được xếp giờ trống kế tiếp hoặc nhận thông báo
  kín lịch; không có hai lịch trùng giờ một bác sĩ.
- **AC-14 (Trường hợp biên):** Với điều kiện lễ tân vừa check-in hoặc hủy lịch đó trong lúc bệnh nhân đang mở hộp thoại,
  khi bệnh nhân xác nhận đổi, thì bị từ chối "Lịch đã thay đổi trạng thái, vui lòng tải lại", danh sách tải lại.

### Phía phòng khám

- **AC-15 (Luồng chính):** Với điều kiện bệnh nhân vừa đổi lịch, khi lễ tân xem danh sách Lịch hẹn (`/admin/bookings`) và
  hàng đợi, thì lịch hiện ở ngày/buổi/bác sĩ mới, không còn ở chỗ cũ; danh sách ghi "Đã đổi lịch N lần" với lịch có số lần
  đổi > 0.

### Chung

- **AC-16 (Trường hợp biên):** Với điều kiện màn hình điện thoại (≥ 360px), khi mở hộp thoại đổi lịch, thì các lựa chọn
  xếp một cột, nút cao ít nhất 44px, không cuộn ngang trang.

## 4. Ảnh hưởng liên Capability

Domain chưa có KB — bỏ phần capability. Blast radius code-level (cần SA/Dev xác nhận):

- **Quy tắc đặt lịch** (`AppointmentService.place` — khoảng ngày, buổi mở, xếp giờ, giới hạn theo ngày, khóa ca/SĐT):
  đổi lịch dùng lại cùng quy tắc; sửa chung phải giữ nguyên hành vi đặt mới của khách, bệnh nhân, lễ tân.
- **Danh sách lễ tân và hàng đợi** (`ReceptionAppointmentController`): đọc lịch sau khi đổi.
- **Khu bệnh nhân** (`PatientAppointmentController`, `MyAppointmentsPage`): thêm cờ được đổi / số lần còn lại.
- **Đề xuất hồi quy cho QA:** đặt lịch web (khách, bản thân, người khác), đặt hộ của lễ tân, giới hạn 2 lịch/ngày, hủy của
  bệnh nhân và lễ tân, danh sách `/admin/bookings`, hàng đợi.

## 5. Giả định

- **GĐ-01:** Đổi được ngày, buổi và bác sĩ/chuyên khoa; người khám, triệu chứng, kênh đặt không đổi (user đã chọn) —
  US-01, US-02, AC-08.
- **GĐ-02:** Giữ nguyên mã lịch, sửa chính lịch đó, số lần đổi tối đa 2 (ràng buộc sẵn trong DB) (user đã chọn) — AC-01,
  AC-02, AC-08.
- **GĐ-03:** Hạn đổi dùng chung cài đặt `booking.cancel_before_hours` với hạn hủy, tính theo giờ hẹn hiện tại (chưa xếp
  giờ thì đầu buổi) — AC-01, AC-03. Nếu muốn hạn riêng thì thêm cài đặt mới.
- **GĐ-04:** Không chọn được giờ cụ thể; có bác sĩ thì tự xếp giờ trống sớm nhất, giống đặt trên web (GĐ-05 spec
  web-booking) — AC-06.
- **GĐ-05:** Phí chỉ định tính theo quy tắc đặt mới tại thời điểm đổi (hiện là 0 vì chưa có bảng giá); đổi sang không chọn
  bác sĩ thì bỏ đánh dấu chỉ định — AC-06, AC-07.
- **GĐ-06:** Lần đổi thất bại (lỗi kiểm tra, kín lịch, trùng lịch hiện tại) không tính vào số lần đổi — AC-09…AC-12.
- **GĐ-07:** Không gửi thông báo cho bác sĩ/lễ tân; lễ tân thấy thay đổi trong danh sách — AC-15.
- **GĐ-08:** Bệnh nhân đổi được lịch do lễ tân đặt hộ cho hồ sơ của mình (giống quyền hủy, GĐ-03 spec patient-history).
- **GĐ-09:** Không lưu lịch sử từng lần đổi (ngày/bác sĩ cũ); chỉ lưu số lần đổi. Nếu cần tra cứu lịch sử đổi thì làm task
  sau (audit log).
