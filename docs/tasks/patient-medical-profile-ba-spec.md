# BA SPEC: Tab "Hồ sơ bệnh án" ở khu bệnh nhân

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Trung bình
- **Domain:** patient / emr (khu bệnh nhân `/me/*`)

## 1. Tổng quan & Mục tiêu

Bệnh nhân hiện chỉ xem được từng lượt khám qua "Lịch sử khám"; thông tin cá nhân (ngày sinh, BHYT, dị ứng…) phải nhờ
lễ tân cập nhật tại quầy, nên thẻ tóm tắt thường ghi "Chưa cập nhật". Tab mới **"Hồ sơ bệnh án"** (cạnh "Lịch sử khám")
cho bệnh nhân:

1. Tự xem và tự sửa thông tin hành chính – y tế trên hồ sơ bệnh nhân của mình. Thông tin sửa ghi thẳng vào hồ sơ bệnh
   nhân dùng chung, nên lễ tân và bác sĩ thấy ngay ở các màn hình đang đọc hồ sơ (quầy lễ tân, hàng chờ, bệnh án).
2. Xem bức tranh tổng hợp qua mọi lượt khám đã có bệnh án đã ký: chẩn đoán, thuốc đã dùng, chỉ số xét nghiệm và sinh
   hiệu theo thời gian, có biểu đồ.

Thay đổi so với task trước: bỏ giả định GĐ-09 của `patient-history-ba-spec.md` ("bệnh nhân không tự sửa dị ứng/BHYT").

## 2. Danh sách User Stories

- **US-01:** Với vai trò là bệnh nhân, tôi muốn mở tab "Hồ sơ bệnh án" trên thanh điều hướng khu của mình, để xem hồ sơ
  sức khỏe ở một chỗ.
- **US-02:** Với vai trò là bệnh nhân, tôi muốn tự cập nhật thông tin cá nhân, BHYT và dị ứng, để nhân viên phòng khám
  có thông tin đúng trước khi tôi đến khám.
- **US-03:** Với vai trò là lễ tân / bác sĩ, tôi muốn thấy ngay thông tin bệnh nhân vừa tự khai ở hồ sơ bệnh nhân, để
  không phải hỏi lại tại quầy và lưu ý dị ứng khi kê đơn.
- **US-04:** Với vai trò là bệnh nhân, tôi muốn xem tổng hợp chẩn đoán, thuốc đã dùng qua các lượt khám, để nhớ bệnh sử
  và báo lại cho bác sĩ.
- **US-05:** Với vai trò là bệnh nhân, tôi muốn xem chỉ số xét nghiệm và sinh hiệu theo thời gian dạng bảng và biểu đồ,
  để theo dõi xu hướng sức khỏe.

## 3. Tiêu chí nghiệm thu (BDD)

### Điều hướng (US-01)

- **AC-01 (Luồng chính):** Với điều kiện bệnh nhân đã đăng nhập, khi ở bất kỳ trang nào của khu `/me/*`, thì thanh điều
  hướng có mục "Hồ sơ bệnh án" đứng sau "Lịch sử khám"; bấm vào mở trang Hồ sơ bệnh án và mục đó được tô sáng.
- **AC-02 (Phân quyền):** Với điều kiện người đăng nhập không phải bệnh nhân (hoặc chưa đăng nhập), khi mở thẳng đường
  dẫn trang Hồ sơ bệnh án, thì được chuyển đi như các trang khác của khu `/me/*` (chưa đăng nhập → trang đăng nhập; vai
  trò khác → trang sau đăng nhập của vai trò đó).
- **AC-03 (Trường hợp biên):** Với điều kiện tài khoản chưa có hồ sơ bệnh nhân, khi mở trang, thì phần thông tin cá nhân
  hiện trạng thái trống kèm hướng dẫn "Hồ sơ được tạo khi bạn đặt lịch khám lần đầu" và nút "Đặt lịch khám"; phần tổng
  hợp hiện "Chưa có lần khám nào".

### Thông tin cá nhân (US-02, US-03)

- **AC-04 (Luồng chính):** Với điều kiện bệnh nhân có hồ sơ, khi mở trang, thì thấy chế độ xem gồm: mã BN, họ tên, ngày
  sinh, giới tính, SĐT liên lạc, CCCD, địa chỉ, số thẻ BHYT, hạn thẻ, mức hưởng BHYT, ghi chú dị ứng; trường trống ghi
  "Chưa cập nhật".
- **AC-05 (Luồng chính):** Với điều kiện đang ở chế độ xem, khi bấm "Cập nhật thông tin", sửa rồi bấm "Lưu", thì thông tin
  được lưu vào hồ sơ bệnh nhân, trang báo "Đã cập nhật hồ sơ" và chế độ xem hiện giá trị mới. Bấm "Hủy" thì bỏ thay đổi.
- **AC-06 (Trường sửa được):** Với điều kiện đang ở chế độ sửa, khi xem biểu mẫu, thì sửa được: họ tên, ngày sinh, giới
  tính, SĐT liên lạc, CCCD, địa chỉ, số thẻ BHYT, hạn thẻ BHYT, ghi chú dị ứng. Mã BN và **mức hưởng BHYT chỉ hiển thị,
  không sửa** (do quầy xác nhận).
- **AC-07 (Ràng buộc):** Với điều kiện bệnh nhân bấm "Lưu", khi dữ liệu không hợp lệ, thì không lưu và báo lỗi ngay tại
  trường:
  - Họ tên trống → "Vui lòng nhập họ tên".
  - SĐT liên lạc trống hoặc sai định dạng số điện thoại Việt Nam → báo lỗi.
  - Ngày sinh ở tương lai → báo lỗi.
  - Số thẻ BHYT không phải 10 hoặc 15 ký tự chữ-số → "Số thẻ BHYT gồm 10 hoặc 15 ký tự chữ-số" (cùng quy tắc tại quầy).
  - CCCD không phải 12 chữ số → báo lỗi.
- **AC-08 (Trường hợp biên):** Với điều kiện CCCD bệnh nhân nhập đã thuộc hồ sơ bệnh nhân khác, khi bấm "Lưu", thì không
  lưu và báo "CCCD đã thuộc hồ sơ khác, vui lòng liên hệ quầy lễ tân".
- **AC-08b (Đổi SĐT):** Với điều kiện bệnh nhân đổi SĐT trên hồ sơ, khi lưu, thì SĐT của hồ sơ bệnh nhân **và** SĐT đăng
  nhập của tài khoản cùng đổi sang số mới; lần sau đăng nhập bằng SĐT mới, SĐT cũ không đăng nhập được nữa. Nếu SĐT mới đã
  thuộc tài khoản khác thì không lưu gì và báo "Số điện thoại đã được tài khoản khác sử dụng".
- **AC-09 (Mức hưởng BHYT):** Với điều kiện bệnh nhân đổi số thẻ BHYT (khác số cũ, kể cả xóa trống), khi lưu, thì mức hưởng
  BHYT cũ bị xóa (hiện "Chờ quầy xác nhận") để lễ tân xác nhận lại khi bệnh nhân đến khám. Không đổi số thẻ thì mức hưởng
  giữ nguyên.
- **AC-10 (Hiển thị cho nhân viên):** Với điều kiện bệnh nhân vừa lưu thay đổi, khi lễ tân mở hộp thoại hồ sơ tại quầy
  hoặc bác sĩ mở lượt khám của bệnh nhân đó, thì thấy giá trị mới (không cần duyệt).
- **AC-11 (Bệnh án đã ký):** Với điều kiện bệnh nhân đổi họ tên / ngày sinh, khi xem lại hồ sơ một lượt khám cũ, thì phần
  thông tin bệnh nhân hiện theo hồ sơ hiện tại (như cách trang đang hoạt động); chẩn đoán, đơn thuốc, kết quả đã ký không
  đổi.
- **AC-12 (Quyền sở hữu):** Với điều kiện bệnh nhân chỉ sửa được hồ sơ của chính tài khoản mình, khi gửi yêu cầu sửa hồ sơ
  khác (dò id), thì bị từ chối như không tìm thấy, không lộ dữ liệu.
- **AC-13 (Thẻ BHYT hết hạn):** Với điều kiện hạn thẻ BHYT đã qua, khi xem, thì cạnh hạn thẻ có nhãn "Hết hạn" (như thẻ
  tóm tắt ở Lịch sử khám).

### Tổng hợp bệnh án (US-04, US-05)

Nguồn dữ liệu: chỉ các lượt khám của hồ sơ bệnh nhân thuộc tài khoản và có bệnh án **đã ký** (cùng phạm vi với "Lịch sử
khám").

- **AC-14 (Luồng chính):** Với điều kiện bệnh nhân có ít nhất một lượt khám có bệnh án đã ký, khi mở trang, thì dưới
  phần thông tin cá nhân có khối "Tổng hợp bệnh án" gồm 3 tab: **Chẩn đoán**, **Thuốc đã dùng**, **Xét nghiệm & sinh
  hiệu**; mặc định mở tab Chẩn đoán.
- **AC-15 (Chẩn đoán):** Với điều kiện ở tab Chẩn đoán, khi xem, thì có bảng mỗi lượt khám một dòng, mới nhất trước:
  ngày khám, chuyên khoa, bác sĩ, mã ICD-10, chẩn đoán, ngày tái khám (nếu có), và liên kết "Xem hồ sơ" mở trang hồ sơ
  lượt khám đó.
- **AC-16 (Thuốc đã dùng):** Với điều kiện ở tab Thuốc đã dùng, khi xem, thì có bảng mỗi dòng thuốc một dòng, mới nhất
  trước: ngày kê, tên thuốc (kèm hoạt chất), liều dùng, số ngày, số lượng, nhãn "Thuốc thay thế" nếu dòng đó là thuốc đã
  thay khi phát, và liên kết tới hồ sơ lượt khám. Lượt khám không kê đơn thì không có dòng.
- **AC-17 (Xét nghiệm – bảng):** Với điều kiện ở tab Xét nghiệm & sinh hiệu, khi xem, thì mỗi chỉ số xét nghiệm có giá trị
  (theo mã chỉ số + đơn vị) là một nhóm, liệt kê các lần đo theo ngày: giá trị, đơn vị, khoảng tham chiếu, cờ Cao/Thấp/
  Bình thường. Chỉ tính phiếu xét nghiệm đã có kết quả.
- **AC-18 (Xét nghiệm – biểu đồ):** Với điều kiện một chỉ số có từ 2 lần đo dạng số trở lên, khi xem, thì có biểu đồ
  đường theo ngày; nếu có khoảng tham chiếu thì hiện vùng/đường tham chiếu; điểm Cao/Thấp được làm nổi bật. Chỉ số chỉ có
  1 lần đo hoặc giá trị không phải số thì chỉ hiện bảng.
- **AC-19 (Sinh hiệu – biểu đồ):** Với điều kiện các lượt khám có sinh hiệu, khi xem, thì có biểu đồ đường theo ngày cho
  huyết áp (tâm thu/tâm trương), mạch, cân nặng (và nhiệt độ, SpO2 nếu có), kèm bảng số liệu. Giá trị trống hoặc không đọc
  được thành số thì bỏ qua điểm đó.
- **AC-20 (Trường hợp biên):** Với điều kiện có lượt khám đã ký nhưng không có xét nghiệm / đơn thuốc / sinh hiệu, khi mở
  tab tương ứng, thì hiện "Chưa có kết quả xét nghiệm" / "Chưa có đơn thuốc" / "Chưa có số liệu sinh hiệu".
- **AC-21 (Trường hợp biên):** Với điều kiện lượt khám có bệnh án chưa ký, khi xem tổng hợp, thì lượt đó không xuất hiện ở
  bất kỳ tab nào.
- **AC-22 (Chỉ đọc):** Với điều kiện ở khối tổng hợp, khi xem, thì không có thao tác sửa; biểu đồ đọc được bằng bàn phím/
  trình đọc màn hình qua bảng số liệu đi kèm.

### Dữ liệu mẫu

- **AC-23:** Với điều kiện chạy migration dữ liệu mẫu, khi đăng nhập **tài khoản bệnh nhân test chính SĐT `0396777333`,
  mật khẩu `12345678`**, thì tài khoản có hồ sơ bệnh nhân với ≥ 4 lượt khám đã ký ở nhiều chuyên khoa, có đơn thuốc (một
  đơn có thuốc thay thế), có ít nhất một chỉ số xét nghiệm đo ≥ 3 lần (có lần vượt khoảng), sinh hiệu ở ≥ 3 lượt khám để
  thấy biểu đồ, và một lượt bệnh án chưa ký (để kiểm AC-21).
- **AC-24 (Trường hợp biên):** Với điều kiện tài khoản SĐT `0396777333` đã tồn tại trên DB (đã tự đăng ký), khi chạy
  migration, thì dùng lại tài khoản và hồ sơ bệnh nhân hiện có, đặt mật khẩu `12345678`, chỉ thêm lượt khám mẫu; chạy lại
  migration không tạo trùng lượt khám.
- **AC-25 (bổ sung theo user):** Với điều kiện chạy migration dữ liệu mẫu lịch hẹn, khi tài khoản test `0396777333` mở
  "Lịch hẹn của tôi", thì có: 1 lịch hôm nay đã check-in (có số thứ tự), lịch sắp tới có bác sĩ / chưa xếp bác sĩ / lịch
  tái khám theo hẹn, 1 lịch đã hủy (có lý do), 1 lịch vắng mặt. Migration riêng (V35) vì V32 đã áp lên DB dev.

## 4. Ảnh hưởng liên Capability

Domain chưa có KB (`docs/knowledge/` chưa có domain) — dựa trên code.

- **Capability đang sửa:** `patient` (hồ sơ bệnh nhân: thêm đường bệnh nhân tự cập nhật), `emr` (đọc tổng hợp bệnh án).
- **Các capability có thể bị ảnh hưởng:**
  - `booking` / quầy lễ tân: đọc họ tên, SĐT, dị ứng, BHYT của hồ sơ bệnh nhân (hàng chờ, check-in, hộp thoại hồ sơ tại
    quầy) — sẽ thấy giá trị bệnh nhân tự khai.
  - `billing`: dùng mức hưởng BHYT — AC-09 xóa mức hưởng khi đổi số thẻ, cần lễ tân xác nhận lại trước khi tính phí.
  - `auth`: đổi SĐT ở hồ sơ đổi luôn SĐT đăng nhập (và họ tên tài khoản) — đăng nhập, quên mật khẩu theo SĐT.
  - Tìm bệnh nhân theo SĐT tại quầy: đổi SĐT liên lạc làm kết quả tìm theo SĐT cũ không còn ra hồ sơ này.
- **Blast radius code-level:** `PatientService.update / updateAtReception / applyReception / validateBhyt` (quy tắc kiểm
  dùng chung), `AppointmentService` dòng đọc `getAllergyNote`/`getPhone` (hàng chờ, check-in), `EmrService` (lịch sử,
  hồ sơ lượt khám), `PatientLayout.tsx` (thanh điều hướng), `HistoryPage.tsx` (thẻ tóm tắt hồ sơ).
- **Đề xuất phạm vi kiểm thử hồi quy cho QA:** cập nhật hồ sơ tại quầy lễ tân; check-in và hàng chờ hiện dị ứng; Lịch sử
  khám và hồ sơ một lượt khám; tìm bệnh nhân theo SĐT tại quầy.

## 5. Giả định

- **GĐ-01 (user đã quyết):** SĐT trên hồ sơ và SĐT đăng nhập là một: đổi ở tab Hồ sơ bệnh án thì đổi cả hai, kiểm trùng
  với tài khoản khác (AC-08b). Đổi SĐT không cần xác thực OTP ở task này (dự án chưa có kênh SMS); họ tên trên tài khoản
  cũng đồng bộ theo họ tên hồ sơ — AC-06, AC-08b. Nếu cần OTP thì làm ở task sau.
- **GĐ-02:** Không lưu lịch sử thay đổi / không duyệt: giá trị mới ghi đè, nhân viên thấy ngay (theo user) — AC-05, AC-10.
  Nếu cần vết thay đổi thì thêm bảng nhật ký ở task sau.
- **GĐ-03:** SĐT liên lạc được trùng với hồ sơ khác (như tại quầy hiện nay, nhiều người dùng chung SĐT gia đình); CCCD thì
  không được trùng — AC-07, AC-08.
- **GĐ-04:** Tổng hợp không phân trang, không lọc theo khoảng thời gian (một bệnh nhân hiếm quá vài chục lượt, như GĐ-13 của
  Lịch sử khám) — AC-15…AC-19.
- **GĐ-05:** Không có tải PDF / in tổng hợp ở task này — AC-14.
- **GĐ-06:** Nhóm chỉ số xét nghiệm theo mã chỉ số + đơn vị; chỉ số không có mã thì nhóm theo tên dịch vụ xét nghiệm —
  AC-17. Nếu sai thì đổi cách nhóm, không ảnh hưởng dữ liệu.
- **GĐ-07:** Thẻ tóm tắt ở trang Lịch sử khám giữ nguyên, có thêm liên kết "Cập nhật" dẫn sang tab Hồ sơ bệnh án — AC-04.
- **GĐ-08:** Dữ liệu mẫu là migration Flyway mới, chạy lại không trùng — AC-23, AC-24.
- **GĐ-09:** Migration chạy trên mọi môi trường có Flyway (kể cả production nếu sau này deploy), nên tài khoản
  `0396777333` / `12345678` sẽ tồn tại ở đó với mật khẩu ai cũng biết. Chấp nhận vì dự án đang ở giai đoạn phát triển, chưa
  có môi trường production; trước khi lên production phải xóa/khóa tài khoản này — AC-23, AC-24.
