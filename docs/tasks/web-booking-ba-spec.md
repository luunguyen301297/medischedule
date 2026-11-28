# BA SPEC: Đặt lịch khám từ trang chủ (khách và bệnh nhân tự đặt)

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Trung bình
- **Domain:** booking (lịch hẹn)

## 1. Tổng quan & Mục tiêu

Form "Đặt lịch khám" ở trang chủ (`BookingWidget`) hiện chỉ giả lập gửi: báo thành công nhưng không lưu gì, nên lễ tân
và quản trị không thấy lịch ở menu Lịch hẹn. Task này cho form gửi lịch thật, để:

- Khách chưa đăng nhập và bệnh nhân đã đăng nhập (đặt cho mình hoặc cho người khác) tạo được lịch hẹn.
- Lịch tự đặt hiện ngay ở `/admin/bookings` (quản trị và lễ tân) với kênh đặt đúng, để lễ tân gọi xác nhận.
- Áp cùng quy tắc với đặt hộ của nhân viên (khoảng ngày, buổi đang mở, giới hạn lịch chờ theo SĐT, chống trùng giờ).

Ngoài phạm vi: OTP / xác thực SĐT, gửi SMS, khách tra cứu / tự hủy / đổi lịch, voucher và phí chỉ định, hiển thị
triệu chứng trên trang danh sách Lịch hẹn (session khác đang đổi trang đó), app mobile.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là khách chưa có tài khoản, tôi muốn đặt lịch khám bằng họ tên và số điện thoại, để không phải
  đăng ký mới đặt được.
- **US-02:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn đặt lịch cho chính mình mà không nhập lại thông tin, để đặt
  nhanh hơn.
- **US-03:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn đặt lịch cho người thân (nhập họ tên và SĐT của họ), để
  đưa người thân đi khám.
- **US-04:** Với vai trò là khách hoặc bệnh nhân, tôi muốn chọn bác sĩ mà không phải chọn giờ, để hệ thống tự xếp giờ
  trống sớm nhất và báo lại cho tôi.
- **US-05:** Với vai trò là lễ tân hoặc quản trị, tôi muốn thấy lịch khách tự đặt trong menu Lịch hẹn với kênh đặt rõ
  ràng và triệu chứng khách mô tả, để gọi xác nhận và chuẩn bị tiếp đón.

## 3. Tiêu chí nghiệm thu (BDD)

### Khách chưa đăng nhập

- **AC-01 (Luồng chính):** Với điều kiện khách chưa đăng nhập, chọn ngày trong 7 ngày tới, chọn buổi đang mở, không
  chọn bác sĩ, nhập họ tên + SĐT hợp lệ, khi bấm "Đặt lịch khám", thì lịch được lưu ở trạng thái "Đã đặt", chưa xếp bác
  sĩ/giờ, kênh **GUEST**, kèm chuyên khoa nếu khách đã chọn; màn hình báo thành công hiện **mã lịch** và tóm tắt lịch.
- **AC-02 (Luồng chính):** Với điều kiện khách nhập SĐT và họ tên trùng (không phân biệt hoa thường, khoảng trắng
  thừa) với một hồ sơ bệnh nhân đang hiệu lực, khi đặt lịch, thì lịch gắn vào hồ sơ đó, không tạo hồ sơ mới; không trùng
  thì tạo hồ sơ mới (chưa gắn tài khoản, nguồn "Khách đặt qua SĐT").
- **AC-03 (Trường hợp biên):** Với điều kiện SĐT đã có đủ số lịch đang chờ khám theo cài đặt
  `booking.max_pending_per_phone` (mặc định 2), khi đặt thêm, thì bị từ chối với thông báo "Số điện thoại này đã có N
  lịch đang chờ khám", không lưu lịch.
- **AC-04 (Trường hợp biên):** Với điều kiện cùng một nguồn truy cập gửi đặt lịch quá nhiều lần trong thời gian ngắn
  (GĐ-04), khi gửi tiếp, thì bị từ chối với thông báo "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút".
- **AC-05 (Trường hợp biên):** Với điều kiện họ tên trống, SĐT không đúng 10 số bắt đầu bằng 0, hoặc triệu chứng quá 500
  ký tự, khi gửi, thì bị từ chối và báo đúng ô lỗi (form đã chặn trước; backend cũng kiểm).

### Bệnh nhân đã đăng nhập

- **AC-06 (Luồng chính):** Với điều kiện bệnh nhân đã đăng nhập và tài khoản có SĐT, khi bấm "Đặt lịch khám cho bạn" rồi
  xác nhận, thì lịch gắn vào hồ sơ bản thân của tài khoản, kênh **WEB**, SĐT liên hệ là SĐT tài khoản; họ tên/SĐT không
  lấy từ dữ liệu trình duyệt gửi lên.
- **AC-07 (Trường hợp biên):** Với điều kiện tài khoản chưa có hồ sơ bản thân, khi đặt cho mình, thì hệ thống tạo hồ sơ
  bản thân từ họ tên và SĐT tài khoản rồi gắn lịch.
- **AC-08 (Trường hợp biên):** Với điều kiện tài khoản chưa có SĐT, khi đặt cho mình, thì bị từ chối với thông báo "Tài
  khoản chưa có số điện thoại, vui lòng cập nhật trước khi đặt".
- **AC-09 (Luồng chính):** Với điều kiện bệnh nhân đã đăng nhập chọn "Đặt lịch cho người khác" và nhập họ tên + SĐT người
  khám, khi xác nhận, thì lịch gắn hồ sơ của người khám (tìm hoặc tạo theo quy tắc AC-02), kênh **WEB**, SĐT liên hệ là
  SĐT người khám; giới hạn lịch chờ (AC-03) tính theo SĐT người khám.
- **AC-10 (Trường hợp biên):** Với điều kiện phiên đăng nhập hết hạn hoặc tài khoản không phải bệnh nhân (nhân viên đang
  đăng nhập ở trang chủ), khi đặt, thì không tạo lịch kênh WEB; tài khoản nhân viên bị từ chối và được hướng dẫn dùng
  menu Lịch hẹn → "Đặt lịch hộ".

### Ngày, buổi, bác sĩ

- **AC-11 (Trường hợp biên):** Với điều kiện ngày khám trước hôm nay hoặc sau hôm nay + 6, hoặc buổi không còn mở, hoặc
  buổi của hôm nay đã kết thúc, khi gửi, thì bị từ chối với thông báo tương ứng ("Chỉ đặt được trong 7 ngày tới", "Buổi
  khám không còn mở", "Buổi khám này của hôm nay đã kết thúc").
- **AC-12 (Luồng chính):** Với điều kiện khách chọn bác sĩ đang trực buổi đã chọn, khi đặt, thì hệ thống xếp **giờ trống
  sớm nhất** của bác sĩ trong buổi đó (hôm nay thì bỏ giờ đã qua), lưu lịch có bác sĩ + giờ + chuyên khoa của bác sĩ,
  đánh dấu là lịch chỉ định; màn hình thành công hiện giờ khám đã xếp.
- **AC-13 (Trường hợp biên):** Với điều kiện bác sĩ đã chọn hết giờ trống trong buổi (hoặc ca đã đủ số bệnh nhân tối đa),
  khi đặt, thì bị từ chối với thông báo "Bác sĩ đã kín lịch buổi này, vui lòng chọn buổi khác hoặc để phòng khám sắp
  xếp", không lưu lịch.
- **AC-14 (Trường hợp biên):** Với điều kiện bác sĩ không còn trực buổi đó hoặc ngừng nhận đặt lịch, khi đặt, thì bị từ
  chối với thông báo "Bác sĩ không trực buổi này".
- **AC-15 (Trường hợp biên):** Với điều kiện hai người cùng đặt một bác sĩ cùng lúc mà chỉ còn một giờ trống, khi cả hai
  gửi, thì chỉ một lịch được giờ đó; người còn lại được xếp giờ trống kế tiếp nếu có, hết giờ thì nhận thông báo AC-13.
  Không bao giờ có hai lịch cùng bác sĩ cùng giờ.
- **AC-16 (Trường hợp biên):** Với điều kiện chuyên khoa đã chọn không còn hoạt động, khi đặt (không chỉ định bác sĩ),
  thì bị từ chối với thông báo "Chuyên khoa không còn hoạt động".

### Triệu chứng và trang quản trị

- **AC-17 (Luồng chính):** Với điều kiện khách nhập mô tả triệu chứng (≤ 500 ký tự), khi đặt, thì triệu chứng được lưu
  cùng lịch hẹn (đã cắt khoảng trắng đầu cuối; để trống thì lưu là không có) và có trong dữ liệu danh sách lịch hẹn của
  trang quản trị.
- **AC-18 (Luồng chính):** Với điều kiện lịch vừa đặt từ trang chủ, khi quản trị hoặc lễ tân mở `/admin/bookings` với
  khoảng ngày chứa ngày khám, thì thấy lịch đó; cột Kênh đặt ghi "Web – khách" (GUEST) hoặc "Web – tài khoản" (WEB),
  không có tên nhân viên đặt hộ; lễ tân hủy được như lịch khác.
- **AC-19 (Luồng chính):** Với điều kiện lịch đặt thành công, khi xem màn hình thành công, thì thấy mã lịch, tóm tắt
  (chuyên khoa, bác sĩ, giờ nếu có, buổi, ngày) và lời nhắn phòng khám sẽ gọi SĐT liên hệ để xác nhận; lỗi từ máy chủ
  thì form giữ nguyên dữ liệu đã nhập và hiện thông báo lỗi tiếng Việt.
- **AC-20 (Trường hợp biên):** Với điều kiện người dùng bấm nút đặt nhiều lần liên tiếp, khi đang gửi, thì chỉ một yêu
  cầu được gửi (nút khóa trong lúc chờ).

## 4. Ảnh hưởng liên Capability

Full Pipeline, domain chưa có KB — bỏ qua. Ghi chú hồi quy cho QA: đặt hộ của nhân viên (`createByStaff`) và danh sách
lịch hẹn dùng chung bảng lịch hẹn, quy tắc giới hạn SĐT và chống trùng giờ; chạy lại test đặt hộ.

## 5. Giả định

- **GĐ-01:** Kênh: khách chưa đăng nhập = GUEST; bệnh nhân có tài khoản đặt trên web (cho mình hoặc người khác) = kênh mới
  **WEB**; APP để dành cho app mobile. Nhãn trang quản trị: GUEST "Web – khách", WEB "Web – tài khoản" (AC-18). Nếu sai
  thì chỉ đổi nhãn/giá trị kênh.
- **GĐ-02:** Đặt cho người khác: hồ sơ người khám tìm/tạo theo họ tên + SĐT người khám, **không** gắn vào tài khoản người
  đặt (không tự thêm người thân vào tài khoản). SĐT liên hệ và giới hạn lịch chờ theo SĐT người khám (AC-09).
- **GĐ-03:** Không xác thực SĐT (user đã chọn). Lịch lưu ngay ở trạng thái "Đã đặt"; lễ tân gọi xác nhận ngoài hệ thống.
- **GĐ-04:** Giới hạn tần suất (AC-04): tối đa 10 lần gửi đặt lịch / 10 phút cho mỗi địa chỉ IP (khách) hoặc mỗi tài
  khoản (đã đăng nhập). Bộ đếm trong bộ nhớ máy chủ, khởi động lại thì đếm lại — chấp nhận ở giai đoạn này.
- **GĐ-05:** Giờ tự xếp (AC-12) là giờ trống sớm nhất theo lưới giờ của ca khám (cùng lưới với đặt hộ). Khách không đổi
  được giờ trên web; muốn đổi thì gọi phòng khám.
- **GĐ-06:** Lịch không chỉ định bác sĩ không chiếm chỗ của bác sĩ nào và không bị giới hạn số lượng theo buổi (giống đặt
  hộ không chỉ định hiện nay); giới hạn duy nhất là số lịch chờ theo SĐT.
- **GĐ-07:** Hiển thị triệu chứng trên trang danh sách Lịch hẹn làm ở task sau (trang đó đang được session khác sửa);
  task này chỉ lưu và trả về trong dữ liệu danh sách.
- **GĐ-08:** Đặt hộ của nhân viên chưa nhập triệu chứng; giữ nguyên hành vi đặt hộ.
