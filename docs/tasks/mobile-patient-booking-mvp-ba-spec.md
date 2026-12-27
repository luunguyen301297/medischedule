# BA SPEC: Lô 2 — Đăng ký & Hồ sơ Cá nhân, Đặt lịch Khám 3 Bước, Quản lý Lịch hẹn, Mã QR Phiếu hẹn & Thông báo Nhắc hẹn

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Lớn
- **Domain:** Ứng dụng di động cho Khách & Bệnh nhân (`mobile`)

## 1. Tổng quan & Mục tiêu

Triển khai trọn vẹn vòng đời đặt lịch và quản lý lịch hẹn cốt lõi (Lô 2 — `mobile-patient-booking-mvp`) trên ứng dụng di động Flutter (`mobile/`), nối tiếp trực tiếp trên nền tảng `MsTheme`, khung điều hướng 4 Tab AI-first và cơ chế xác thực `PATIENT` đã hoàn thành ở Lô 1. Toàn bộ tính năng tái sử dụng `100%` các `API` hiện có của máy chủ `backend` (`:8085`) mà không thay đổi bất kỳ bảng dữ liệu hay hợp đồng `API` nào.

Giá trị nghiệp vụ mang lại sau Lô 2:
- **Hoàn thiện hành trình tài khoản Bệnh nhân:** Khách mới có thể tự đăng ký tài khoản `PATIENT` ngay trên ứng dụng và quản lý hồ sơ hành chính, thẻ BHYT, tiền sử dị ứng của bản thân.
- **Đặt lịch khám 3 bước không rào cản:** Phục vụ đồng thời cả **Khách chưa đăng nhập**, **Bệnh nhân đặt cho bản thân** và **Bệnh nhân đặt hộ người thân**, minh bạch phụ phí chỉ định bác sĩ theo chuyên khoa và hỗ trợ gửi yêu cầu đặt đích danh bác sĩ.
- **Chủ động quản lý lịch hẹn:** Bệnh nhân xem danh sách lịch hẹn lọc theo từng người khám, theo dõi phòng khám và số thứ tự (`queueNumber`), tự hủy lịch hoặc tự đổi lịch trong hạn quy định (tối đa `2` lần đổi).
- **Trải nghiệm di động đặc thù tại phòng khám:** Cung cấp ngay **Mã QR Phiếu hẹn (`QR Check-in Pass`)** để xuất trình nhanh tại quầy lễ tân, đồng bộ **Chuông thông báo** từ hệ thống và **Nhắc đến giờ hẹn trên thiết bị** giúp người bệnh không bỏ lỡ lượt khám.

## 2. Danh sách User Stories

- **US-01 (Đăng ký tài khoản Bệnh nhân mới):** Với vai trò là khách chưa có tài khoản, tôi muốn đăng ký tài khoản bệnh nhân mới bằng họ tên, email, số điện thoại và mật khẩu ngay trên ứng dụng và được tự động đăng nhập sau khi tạo xong, để tôi bắt đầu lưu trữ lịch hẹn và hồ sơ sức khỏe lâu dài.
- **US-02 (Xem và cập nhật Hồ sơ bệnh nhân cá nhân):** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn xem và cập nhật hồ sơ cá nhân của mình (ngày sinh, giới tính, số CCCD, địa chỉ, số thẻ và hạn thẻ BHYT, ghi chú dị ứng), để phòng khám có sẵn thông tin chính xác khi tiếp đón và kê đơn.
- **US-03 (Tra cứu danh mục Chuyên khoa và Đội ngũ Bác sĩ):** Với vai trò là khách hoặc bệnh nhân, tôi muốn xem danh sách đầy đủ các chuyên khoa và bác sĩ đang hoạt động, lọc bác sĩ theo chuyên khoa và chọn đặt lịch trực tiếp với bác sĩ mong muốn (hoặc gửi yêu cầu đặt đích danh khi bác sĩ chưa mở ca trực), để tôi chọn đúng người khám phù hợp với nhu cầu.
- **US-04 (Wizard Đặt lịch khám 3 bước cho Khách, Bệnh nhân và Đặt hộ):** Với vai trò là khách hoặc bệnh nhân, tôi muốn hoàn tất đặt lịch khám chỉ qua 3 bước rõ ràng (Chọn ngày/buổi/chuyên khoa/bác sĩ kèm phụ phí chỉ định → Chọn người khám cho bản thân, đặt hộ người thân hoặc nhập thông tin khách → Xem tóm tắt và xác nhận), để tôi giữ chỗ khám nhanh chóng mà không bị rối thao tác.
- **US-05 (Xử lý lỗi đặt lịch an toàn không mất dữ liệu):** Với vai trò là người đang điền phiếu đặt lịch, tôi muốn ứng dụng giữ nguyên các thông tin đã chọn và hiển thị thông báo lỗi tiếng Việt rõ ràng khi ca khám vừa kín chỗ, vượt giới hạn lịch chờ hoặc nhập sai trường dữ liệu, để tôi chỉnh sửa nhanh mà không phải nhập lại từ đầu.
- **US-06 (Xem và lọc danh sách Lịch hẹn của tôi):** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn xem danh sách lịch hẹn tách rõ nhóm **Sắp tới** và **Lịch sử**, lọc nhanh theo từng người khám (bản thân hoặc người thân đã đặt hộ) và thấy rõ mã lịch, giờ khám, phòng khám, số thứ tự, để tôi quản lý lịch đi khám cho cả gia đình ở một nơi.
- **US-07 (Tự hủy lịch hẹn trong thời hạn cho phép):** Với vai trò là bệnh nhân có lịch hẹn sắp tới còn trong hạn hủy, tôi muốn tự hủy lịch kèm lý do hủy rõ ràng, để tôi giải phóng khung giờ cho phòng khám khi có việc đột xuất mà không cần gọi điện.
- **US-08 (Tự đổi lịch hẹn tối đa 2 lần với kiểm soát bác sĩ trực):** Với vai trò là bệnh nhân có lịch hẹn còn hạn và còn lượt đổi (tối đa `2` lần), tôi muốn đổi sang ngày hoặc buổi khám mới với thông tin chuyên khoa và bác sĩ được điền sẵn, đồng thời được cảnh báo rõ nếu bác sĩ cũ không trực ở buổi mới, để tôi chủ động dời lịch mà không vô tình mất bác sĩ chỉ định ngoài ý muốn.
- **US-09 (Mã QR Phiếu hẹn xuất trình nhanh tại quầy lễ tân):** Với vai trò là khách vừa đặt lịch xong hoặc bệnh nhân có lịch hẹn sắp tới, tôi muốn mở thẻ **Mã QR Phiếu hẹn** hiển thị mã QR sắc nét của `bookingCode` kèm thông tin tóm tắt và nút sao chép mã lịch, để lễ tân quét hoặc tra cứu tiếp đón nhanh tại quầy.
- **US-10 (Trung tâm Chuông thông báo Bệnh nhân):** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn thấy biểu tượng chuông thông báo kèm số lượng chưa đọc trên thanh tiêu đề, mở xem danh sách thông báo của tài khoản và đánh dấu đã đọc, để tôi nắm kịp thời các thay đổi về lịch hẹn, điều phối ca khám và lời nhắc từ phòng khám.
- **US-11 (Nhắc đến giờ hẹn trên thiết bị và thẻ nhắc ngày khám):** Với vai trò là người có lịch hẹn sắp tới, tôi muốn thiết bị tự động lên lịch nhắc trước giờ khám và ghim thẻ nhắc nổi bật ngay trên màn hình chính trong ngày có lịch khám, để tôi chuẩn bị đi khám đúng giờ.

## 3. Tiêu chí nghiệm thu (BDD)

### 3.1. Đăng ký Tài khoản & Hồ sơ Cá nhân

- **AC-01 (Luồng chính — Đăng ký tài khoản Bệnh nhân thành công):** Với điều kiện người dùng chưa đăng nhập và mở màn hình Đăng ký từ màn hình Đăng nhập hoặc mục `Tài khoản`, khi người dùng nhập hợp lệ họ tên, email, số điện thoại, mật khẩu (tối thiểu 6 ký tự) và bấm **"Tạo tài khoản"**, thì ứng dụng gọi `POST /api/auth/register`, lưu bảo mật `accessToken` nhận được, thiết lập phiên đăng nhập `PATIENT` và đưa người dùng về màn hình đang thao tác kèm thông báo đăng ký thành công.
- **AC-02 (Trường hợp biên — Đăng ký trùng Email/Số điện thoại hoặc dữ liệu không hợp lệ):** Với điều kiện email hoặc số điện thoại đã tồn tại trên hệ thống hoặc sai định dạng, khi người dùng gửi biểu mẫu Đăng ký và máy chủ trả về lỗi `400` hoặc `409` kèm `{code, message, fields}`, thì ứng dụng hiển thị đúng thông báo lỗi tiếng Việt dưới trường tương ứng (hoặc hộp báo lỗi chung) và giữ nguyên dữ liệu đã nhập.
- **AC-03 (Luồng chính — Xem và cập nhật Hồ sơ bệnh nhân của tôi):** Với điều kiện người dùng đã đăng nhập tài khoản `PATIENT` và mở màn hình **Hồ sơ cá nhân** tại mục `Tài khoản`, khi màn hình tải dữ liệu từ `GET /api/patient/profiles/me` (kể cả khi máy chủ trả `204` do tài khoản mới chưa có hồ sơ, ứng dụng tự điền sẵn họ tên và số điện thoại từ tài khoản) rồi người dùng cập nhật thông tin và bấm **"Lưu hồ sơ"**, thì ứng dụng gửi `PUT /api/patient/profiles/me`, hiển thị thông báo lưu thành công và cập nhật lại thông tin hồ sơ (bao gồm ghi chú chờ quầy xác nhận mức hưởng BHYT nếu có số thẻ BHYT nhưng `bhytRate = null`).

### 3.2. Tra cứu Chuyên khoa / Bác sĩ & Wizard Đặt lịch 3 bước

- **AC-04 (Luồng chính — Tra cứu Chuyên khoa & Đội ngũ Bác sĩ):** Với điều kiện người dùng bấm **"Xem tất cả"** ở khu vực Chuyên khoa trên mục `Trợ lý y tế` (hoặc mở danh mục Bác sĩ), khi màn hình tải `GET /api/public/specialties` và `GET /api/public/doctors`, thì ứng dụng hiển thị danh sách bác sĩ phẳng kèm học vị, chuyên khoa, nhãn nhận đặt chỉ định, cho phép lọc theo chuyên khoa hoặc tìm theo tên và bấm **"Đặt lịch"** để mở Wizard Đặt lịch với chuyên khoa/bác sĩ đó được chọn sẵn.
- **AC-05 (Trường hợp biên — Gửi yêu cầu đặt đích danh bác sĩ chờ xếp ca):** Với điều kiện người dùng chọn một bác sĩ có `acceptsDesignation = true` từ danh mục Bác sĩ và chọn gửi **Yêu cầu đặt đích danh theo buổi**, khi người dùng chọn ngày, buổi khám (`GET /api/public/booking/shifts`), nhập họ tên + số điện thoại (nếu là Khách) và gửi yêu cầu, thì ứng dụng gọi `POST /api/public/doctor-requests` (với Khách) hoặc `POST /api/doctor-requests` (với Bệnh nhân) và hiển thị xác nhận phòng khám đã ghi nhận yêu cầu chờ xếp ca.
- **AC-06 (Luồng chính — Bước 1 Wizard Đặt lịch: Ngày, Buổi, Chuyên khoa, Bác sĩ & Phụ phí chỉ định):** Với điều kiện người dùng mở Wizard Đặt lịch khám, khi người dùng chọn ngày khám và buổi khám (`GET /api/public/booking/shifts`), thì ứng dụng tải danh sách bác sĩ trực ca từ `GET /api/public/booking/doctors`; nếu người dùng chọn một bác sĩ cụ thể, ứng dụng tự động đồng bộ chuyên khoa của bác sĩ đó và hiển thị rõ **Phụ phí chỉ định** tương ứng của chuyên khoa từ `GET /api/public/designation-fees` (hoặc ghi rõ `"Phòng khám sắp xếp bác sĩ khi tiếp đón"` nếu không chọn bác sĩ).
- **AC-07 (Luồng chính — Bước 2 & Bước 3 Đặt lịch cho Khách chưa đăng nhập):** Với điều kiện người dùng đang ở chế độ Khách và đã hoàn tất Bước 1, khi người dùng nhập họ tên, số điện thoại hợp lệ và triệu chứng (tùy chọn) ở Bước 2 rồi bấm **"Xác nhận đặt lịch"** ở Bước 3, thì ứng dụng gọi `POST /api/public/bookings` và hiển thị màn hình Phiếu hẹn thành công gồm mã đặt lịch `bookingCode`, ngày buổi/giờ khám dự kiến (theo múi giờ phòng khám `+07:00`), **Mã QR Phiếu hẹn** và lối tắt đặt lịch nhắc giờ hẹn.
- **AC-08 (Luồng chính — Bước 2 & Bước 3 Đặt lịch cho Bệnh nhân và Đặt hộ người thân):** Với điều kiện người dùng đã đăng nhập tài khoản `PATIENT`, khi ở Bước 2 người dùng chọn **"Cho bản thân"** (tự lấy họ tên và số điện thoại tài khoản) hoặc chọn **"Đặt hộ người thân"** (nhập họ tên người khám, nếu để trống số điện thoại thì hiển thị rõ sẽ dùng số điện thoại tài khoản) và bấm **"Xác nhận đặt lịch"** ở Bước 3, thì ứng dụng gọi `POST /api/bookings` (kèm đối tượng `other` khi đặt hộ), hiển thị màn hình Phiếu hẹn thành công và tự làm mới danh sách `Lịch hẹn của tôi`.
- **AC-09 (Trường hợp biên — Lỗi hết chỗ, vượt giới hạn lịch chờ hoặc thao tác quá nhanh):** Với điều kiện người dùng bấm xác nhận đặt lịch nhưng máy chủ trả về lỗi `400`, `409` (ví dụ ca khám vừa kín chỗ, trùng lịch hoặc vượt số lịch chờ tối đa) hoặc `429` (`RATE_LIMITED`), khi ứng dụng nhận phản hồi lỗi, thì ứng dụng không xóa trắng biểu mẫu, đóng hộp chờ tải và hiển thị nguyên văn thông báo tiếng Việt từ máy chủ để người dùng đổi buổi/bác sĩ ngay.

### 3.3. Quản lý Lịch hẹn của tôi (Xem, Lọc, Tự hủy, Tự đổi lịch)

- **AC-10 (Luồng chính — Xem và lọc Lịch hẹn của tôi theo người khám):** Với điều kiện người dùng đã đăng nhập `PATIENT` và mở mục `Lịch hẹn`, khi ứng dụng tải `GET /api/patient/appointments`, thì màn hình hiển thị dải chip lọc theo danh sách `people` (`Tất cả`, `Bản thân`, các người thân đã đặt hộ), phân tách rõ nhóm lịch **Sắp tới** và **Lịch sử**, hiển thị trạng thái tiếng Việt kèm biểu tượng, mã lịch, ngày giờ/buổi, bác sĩ, phòng khám và số thứ tự (`queueNumber` nếu có).
- **AC-11 (Luồng chính — Tự hủy lịch hẹn trong hạn quy định):** Với điều kiện một lịch hẹn có `cancellable = true`, khi bệnh nhân bấm **"Hủy lịch"**, nhập lý do hủy không rỗng và xác nhận, thì ứng dụng gọi `POST /api/patient/appointments/{id}/cancel`, cập nhật trạng thái lịch thành **Đã hủy**, hủy thông báo nhắc giờ hẹn trên thiết bị của lịch đó và hiển thị thông báo thành công.
- **AC-12 (Luồng chính & Trường hợp biên — Tự đổi lịch hẹn tối đa 2 lần và bảo vệ bác sĩ chỉ định):** Với điều kiện một lịch hẹn có `reschedulable = true` (số lần đã đổi `rescheduleCount < 2`), khi bệnh nhân mở màn hình **"Đổi lịch"**, thì ứng dụng điền sẵn chuyên khoa và bác sĩ hiện tại, khóa không cho chọn lại đúng cặp `ngày + buổi` của lịch cũ; nếu ở ngày/buổi mới bác sĩ cũ không trực hoặc đã kín chỗ, ứng dụng hiển thị cảnh báo rõ ràng và khóa nút **"Xác nhận đổi"** cho tới khi bệnh nhân chủ động chọn bác sĩ khác hoặc chọn để phòng khám sắp xếp; khi gửi hợp lệ tới `POST /api/patient/appointments/{id}/reschedule`, ứng dụng cập nhật lịch hẹn mới và đặt lại mốc nhắc giờ hẹn.
- **AC-13 (Trường hợp biên — Lịch hẹn hết hạn hủy/đổi hoặc đã hết 2 lượt đổi):** Với điều kiện lịch hẹn có `cancellable = false` hoặc `reschedulable = false`, khi bệnh nhân xem thẻ lịch hẹn, thì ứng dụng ẩn hoặc khóa nút Hủy/Đổi tương ứng và hiển thị dòng giải thích rõ lý do (quá hạn trước giờ khám `cancelBeforeHours` tiếng hoặc đã dùng đủ `2/2` lượt đổi).

### 3.4. Mã QR Phiếu hẹn, Chuông Thông báo & Nhắc đến giờ hẹn

- **AC-14 (Luồng chính — Hiển thị Mã QR Phiếu hẹn Check-in và sao chép mã lịch):** Với điều kiện người dùng vừa đặt lịch thành công (cả Khách và Bệnh nhân) hoặc bấm **"Mã QR Check-in"** trên một thẻ lịch hẹn sắp tới, khi hộp Phiếu hẹn QR mở ra, thì ứng dụng hiển thị hình Mã QR phẳng sắc nét được tạo trực tiếp từ dữ liệu phiếu hẹn (`bookingCode`), kèm mã chữ lớn dễ đọc, tên người khám, ngày buổi/giờ khám và nút **"Sao chép mã lịch"** hoạt động được.
- **AC-15 (Luồng chính — Chuông thông báo và đánh dấu đã đọc):** Với điều kiện người dùng đã đăng nhập `PATIENT`, khi ở màn hình chính ứng dụng tải `GET /api/patient/notifications/unread-count`, thì thanh tiêu đề hiển thị biểu tượng chuông kèm số thông báo chưa đọc (ẩn số khi bằng `0`); khi bấm vào chuông, ứng dụng mở màn hình Thông báo (`GET /api/patient/notifications`), cho phép chạm vào thông báo chưa đọc hoặc bấm **"Đánh dấu tất cả đã đọc"** (`POST /api/patient/notifications/read`) và cập nhật giảm số đếm chưa đọc ngay lập tức.
- **AC-16 (Luồng chính — Lập lịch Nhắc đến giờ hẹn và Thẻ nhắc ngày khám):** Với điều kiện người dùng đặt lịch thành công hoặc tài khoản `PATIENT` có lịch hẹn `BOOKED` / `CHECKED_IN` sắp tới, khi dữ liệu lịch hẹn được đồng bộ, thì ứng dụng lập lịch nhắc cục bộ trước giờ khám (`24 giờ` và `2 giờ`, có nút bật/tắt nhắc hẹn rõ ràng) và nếu lịch hẹn diễn ra vào **ngày hôm nay**, đầu mục `Trợ lý y tế` và mục `Lịch hẹn` tự động ghim thẻ nổi **"Hôm nay bạn có lịch khám"** hiển thị nhanh giờ/buổi, phòng khám, số thứ tự và nút mở ngay **Mã QR Check-in**.
- **AC-17 (Luồng chính — Quy chuẩn giao diện phẳng & trợ năng Lô 2):** Với điều kiện người dùng thao tác trên toàn bộ các màn hình mới của Lô 2 và phóng to tỷ lệ chữ hệ thống lên `130%` (`textScaler = 1.3`) trên khung màn hình `360dp`, thì không có thành phần nào sử dụng bóng đổ (`elevation = 0`), chỉ dùng màu nhấn `#0E7490`, mọi nút chạm/chip đạt tối thiểu `48dp` và không xảy ra lỗi tràn khung chữ (`RenderFlex overflowed`).

## 4. Ảnh hưởng liên Capability

Bỏ qua mục này vì Lô 2 thuộc `Full Pipeline` phát triển mới trên ứng dụng khách `mobile/`, chỉ tiêu thụ các `API` sẵn có và không sửa đổi bất kỳ mã nguồn nào của `backend` hay `web`.

## 5. Giả định

- **GĐ-01 (Định dạng nội dung Mã QR Phiếu hẹn):** Mã QR trên thẻ `QR Check-in Pass` mã hóa trực tiếp chuỗi `bookingCode` chuẩn của hệ thống (ví dụ `MS-...`) để khi nhân viên lễ tân dùng súng quét mã vạch/QR quét vào ô tìm kiếm trên cổng Web Lễ tân là khớp ngay lập tức với mã lịch mà không cần sửa phần mềm quầy lễ tân (áp dụng cho `AC-14`). Nếu sau này quầy lễ tân đổi sang định dạng URL sâu thì chỉ cần cập nhật chuỗi đầu vào của widget sinh QR.
- **GĐ-02 (Dải ngày chọn nhanh khi đặt và đổi lịch):** Thanh chọn ngày ngang trên di động hiển thị mặc định `14` ngày liên tiếp tính từ hôm nay kèm nút mở bộ chọn lịch tháng nếu bệnh nhân muốn chọn ngày xa hơn (áp dụng cho `AC-06`, `AC-12`), giúp chọn trong 1 chạm tương đồng dải ngày nhanh trên bản Web nhưng linh hoạt hơn cho lịch tái khám.
- **GĐ-03 (Hành vi Nhắc đến giờ hẹn theo nền tảng chạy):** Trên thiết bị di động gốc (Android/iOS), dịch vụ nhắc hẹn đăng ký thông báo đẩy cục bộ của hệ điều hành ở các mốc trước `24 giờ` và `2 giờ` so với `startAt` (hoặc giờ bắt đầu ca khám `workShiftStart` nếu lịch chưa xếp giờ cụ thể); khi xem bản chạy trên trình duyệt Web (`Chrome`), dịch vụ lưu trạng thái bật nhắc hẹn và hiển thị trực quan mốc giờ sẽ nhắc cùng thẻ nhắc nổi trong ứng dụng mà không làm lỗi trình duyệt (áp dụng cho `AC-16`).
- **GĐ-04 (Bảo toàn giao diện màn hình Trợ lý y tế hiện có):** Màn hình `AssistantHomeScreen` hiện tại được giữ nguyên bố cục và thẩm mỹ; Lô 2 chỉ gắn sự kiện thật cho nút **"Đặt lịch khám ngay"**, nút **"Xem tất cả"** chuyên khoa, nút đặt lịch trên thẻ gợi ý trong khung chat, bổ sung biểu tượng **Chuông thông báo** trên thanh tiêu đề (khi đã đăng nhập) và thẻ **"Hôm nay bạn có lịch khám"** (khi có lịch trong ngày) (áp dụng cho `AC-04`, `AC-06`, `AC-15`, `AC-16`).

## 6. Kết quả Kiểm thử & Nghiệm thu QA (Lô 2)

- **Phân tích tĩnh (`flutter analyze`):** `0` lỗi, `0` cảnh báo (`No issues found!`).
- **Unit & Widget Test (`flutter test`):** `14/14` test cases **PASSED** (`100%`, bao gồm cả bộ test hồi quy Lô 1 và bộ test nghiệp vụ + `textScaler = 1.3` của Lô 2).
- **Kiểm thử thực tế Backend (`:8085`) & Google Chrome (`:5175`):** Đã kiểm chứng thực tế toàn bộ mã phản hồi `200`, `201`, `204`, `400`, `401`, `403`, `409` cho Đăng ký, Hồ sơ cá nhân, Đặt lịch Khách/Bệnh nhân/Đặt hộ, Đổi lịch, Hủy lịch và Thông báo; đã dọn sạch `100%` dữ liệu QA tạm trong PostgreSQL (`0|0|0` bản ghi còn sót) và mở ứng dụng trên Google Chrome tại `http://localhost:5175`.

| Mã AC | Hạng mục nghiệm thu | Kết quả |
|---|---|---|
| `AC-01` | Đăng ký tài khoản Bệnh nhân mới (`POST /api/auth/register`) & tự đăng nhập phiên `PATIENT` | **PASS** |
| `AC-02` | Hiển thị lỗi tiếng Việt theo trường khi trùng Email/SĐT (`409`) hoặc sai định dạng (`400`), giữ nguyên dữ liệu form | **PASS** |
| `AC-03` | Xem & cập nhật Hồ sơ cá nhân (`GET/PUT /api/patient/profiles/me`), xử lý hồ sơ mới & thẻ BHYT chờ xác nhận | **PASS** |
| `AC-04` | Tra cứu Chuyên khoa & Đội ngũ Bác sĩ (`GET /api/public/doctors`), lọc và mở Đặt lịch chọn sẵn bác sĩ | **PASS** |
| `AC-05` | Gửi Yêu cầu đặt đích danh bác sĩ theo buổi (`POST /api/public/doctor-requests` & `/api/doctor-requests`) | **PASS** |
| `AC-06` | Bước 1 Wizard Đặt lịch: ngày, buổi, chuyên khoa, bác sĩ trực ca & Phụ phí chỉ định theo khoa | **PASS** |
| `AC-07` | Bước 2 & 3 Đặt lịch cho Khách chưa đăng nhập (`POST /api/public/bookings`) + nhận Mã lịch & Mã QR | **PASS** |
| `AC-08` | Bước 2 & 3 Đặt lịch cho Bệnh nhân & Đặt hộ người thân (`POST /api/bookings`) | **PASS** |
| `AC-09` | Giữ nguyên dữ liệu biểu mẫu & báo lỗi tiếng Việt khi gặp `400` / `409` / `429` | **PASS** |
| `AC-10` | Xem và lọc `Lịch hẹn của tôi` theo người khám (`people`), phân nhóm Sắp tới / Lịch sử, hiện Phòng & `STT` | **PASS** |
| `AC-11` | Tự hủy lịch hẹn trong hạn (`POST .../cancel`), xóa lịch nhắc trên máy & chặn hủy lặp (`409`) | **PASS** |
| `AC-12` | Tự đổi lịch tối đa `2` lần (`POST .../reschedule`), khóa ca cũ, cảnh báo & khóa nút khi bác sĩ chỉ định cũ không trực | **PASS** |
| `AC-13` | Ẩn/khóa thao tác Hủy/Đổi khi quá hạn `cancelBeforeHours` hoặc hết `2/2` lượt đổi kèm giải thích | **PASS** |
| `AC-14` | Mã QR Phiếu hẹn Check-in (`MsQrCodeView` chuẩn ISO) + sao chép `bookingCode` | **PASS** |
| `AC-15` | Chuông thông báo khu Bệnh nhân (`unread-count`) & đánh dấu đã đọc (`POST /api/patient/notifications/read`) | **PASS** |
| `AC-16` | Nhắc đến giờ hẹn trên thiết bị (`24h` & `2h`) & Thẻ nổi `"Hôm nay bạn có lịch khám"` trên Tab 1 & Tab 2 | **PASS** |
| `AC-17` | Giao diện phẳng (`elevation = 0`), màu `#0E7490`, nút chạm `>= 48dp`, không tràn chữ ở `130%` trên `360dp` | **PASS** |
