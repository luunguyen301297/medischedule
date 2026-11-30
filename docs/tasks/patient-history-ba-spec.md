# BA SPEC: Khu bệnh nhân — Lịch hẹn của tôi, Lịch sử khám, Hồ sơ khám bệnh

- **Trạng thái:** Đã phê duyệt (30/11/2026)
- **Độ phức tạp:** Lớn
- **Domain:** Đặt lịch (booking) + Bệnh án (emr) + Bệnh nhân (patient)
- **Mockup đã duyệt:** https://claude.ai/artifact/YBcGH6jfQ5L7TVNmTU3jpC (3 màn: Lịch hẹn, Lịch sử khám, Hồ sơ khám)

## 1. Tổng quan & Mục tiêu

Bệnh nhân có tài khoản hiện đặt được lịch trên web nhưng sau đó không xem lại được gì: không biết lịch nào sắp tới, không
tự hủy được, không xem được kết quả các lần khám trước. Task này mở khu bệnh nhân trên web (`features/patient`) gồm:

- **Lịch hẹn của tôi:** lịch sắp tới, đã qua, đã hủy của bản thân, người thân trong tài khoản và người khác mà tài khoản
  đã đặt hộ; tự hủy lịch.
- **Lịch sử khám:** các lượt khám đã xong có bệnh án bác sĩ đã ký, kèm tóm tắt hồ sơ (BHYT, dị ứng).
- **Hồ sơ khám bệnh:** chi tiết một lượt khám — sinh hiệu, triệu chứng, chẩn đoán ICD-10, cận lâm sàng, đơn thuốc, lời
  dặn, hẹn tái khám. Chỉ xem, không sửa.

Giá trị: giảm cuộc gọi tới quầy để hỏi/hủy lịch, giải phóng giờ khám bị bỏ sớm hơn, bệnh nhân tự theo dõi kết quả khám.

Ngoài phạm vi: bệnh nhân tự đổi lịch (task sau — nút "Đổi lịch" trong mockup không làm), tải PDF / in bệnh án, màn bác
sĩ nhập bệnh án, thêm/sửa hồ sơ người thân, đánh giá sau khám, thông báo nhắc lịch, app mobile.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn xem các lịch hẹn sắp tới của mình và người thân, để biết
  ngày, buổi, giờ, bác sĩ, phòng và mã lịch khi đến khám.
- **US-02:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn xem cả lịch tôi đã đặt cho người khác (chưa gắn vào tài
  khoản), để theo dõi và hủy giúp họ.
- **US-03:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn xem lịch đã qua và lịch đã hủy, để biết lần nào đã khám, lần
  nào vắng mặt, lần nào bị hủy và vì sao.
- **US-04:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn tự hủy một lịch chưa tới giờ kèm lý do, để không phải gọi
  phòng khám và nhường giờ cho người khác.
- **US-05:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn xem danh sách các lần đã khám của từng hồ sơ trong tài khoản,
  lọc theo chuyên khoa và năm, để nắm lịch sử sức khỏe.
- **US-06:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn xem chi tiết bệnh án một lần khám (sinh hiệu, chẩn đoán, kết
  quả xét nghiệm, đơn thuốc, lời dặn, ngày tái khám), để làm theo hướng dẫn và mang theo khi khám nơi khác.
- **US-07:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn thấy tóm tắt hồ sơ (mã bệnh nhân, ngày sinh, BHYT, dị ứng),
  để kiểm tra phòng khám đang lưu đúng thông tin.

## 3. Tiêu chí nghiệm thu (BDD)

### Vào khu bệnh nhân

- **AC-01 (Luồng chính):** Với điều kiện người dùng đăng nhập bằng tài khoản vai trò Bệnh nhân, khi ở trang sau đăng nhập
  hoặc mở menu tài khoản, thì có lối vào "Lịch hẹn của tôi" và "Lịch sử khám"; trong khu bệnh nhân có thanh điều hướng gồm
  "Lịch hẹn", "Lịch sử khám" (trang Hồ sơ khám mở từ một lượt khám, không có mục điều hướng riêng); trang mặc định là
  "Lịch hẹn".
- **AC-02 (Trường hợp biên):** Với điều kiện chưa đăng nhập, khi mở đường dẫn khu bệnh nhân, thì được chuyển tới trang
  đăng nhập; đăng nhập xong quay lại đúng trang đã mở.
- **AC-03 (Trường hợp biên):** Với điều kiện đăng nhập bằng tài khoản nhân viên (quản trị, bác sĩ, lễ tân, dược sĩ), khi
  mở khu bệnh nhân hoặc gọi API của khu này, thì bị từ chối (không có quyền).

### Lịch hẹn của tôi

- **AC-04 (Luồng chính):** Với điều kiện tài khoản có hồ sơ bản thân, hồ sơ người thân và lịch đã đặt cho người khác, khi
  mở "Lịch hẹn", thì danh sách gồm: (a) lịch của mọi hồ sơ thuộc tài khoản (kể cả lịch do lễ tân đặt hộ hoặc khám vãng
  lai), và (b) lịch mà tài khoản này đã đặt trên web cho người không thuộc tài khoản. Không có lịch của tài khoản khác.
- **AC-05 (Luồng chính):** Với điều kiện có nhiều người khám trong danh sách, khi xem "Lịch hẹn", thì có bộ chọn "Tất cả
  hồ sơ" và từng người khám (hồ sơ bản thân đứng đầu, ghi quan hệ: Bản thân / Con / Bố mẹ / Khác; người được đặt hộ ngoài
  tài khoản ghi "Đặt hộ"); chọn một người thì chỉ còn lịch của người đó; mặc định "Tất cả hồ sơ".
- **AC-06 (Luồng chính):** Với điều kiện có lịch ở các trạng thái khác nhau, khi xem "Lịch hẹn", thì chia 3 tab kèm số
  lượng: **Sắp tới** = "Đã đặt", "Đã check-in", "Đang khám"; **Đã qua** = "Đã khám", "Vắng mặt"; **Đã hủy** = "Đã hủy".
  Tab Sắp tới sắp theo ngày khám tăng dần (lịch gần nhất đứng đầu và được làm nổi bật); hai tab còn lại sắp giảm dần.
- **AC-07 (Luồng chính):** Với điều kiện một lịch ở tab Sắp tới, khi xem thẻ lịch, thì thấy: ngày khám (thứ, ngày,
  tháng), buổi, giờ hẹn, bác sĩ (ghi "chỉ định" nếu đặt đích danh), chuyên khoa, phòng, mã lịch, trạng thái, người khám
  kèm quan hệ, phụ phí chỉ định (nếu > 0), triệu chứng đã khai (nếu có), kênh và ngày đặt.
- **AC-08 (Trường hợp biên):** Với điều kiện lịch chưa xếp bác sĩ/giờ, khi xem thẻ lịch, thì thay chỗ giờ và bác sĩ bằng
  câu "Chưa xếp bác sĩ, phòng khám xếp khi bạn check-in tại quầy"; vẫn hiện chuyên khoa nếu đã chọn.
- **AC-09 (Luồng chính):** Với điều kiện lịch đã check-in, khi xem thẻ lịch, thì thấy số thứ tự trong ca và giờ check-in.
- **AC-10 (Luồng chính):** Với điều kiện lịch "Đã khám" của hồ sơ thuộc tài khoản và có bệnh án đã ký, khi xem dòng lịch ở
  tab Đã qua, thì có nút "Xem hồ sơ khám" mở đúng hồ sơ lượt khám đó (AC-21). Lịch "Vắng mặt", lịch chưa có bệnh án đã ký,
  và lịch của người đặt hộ ngoài tài khoản không có nút này.
- **AC-11 (Luồng chính):** Với điều kiện lịch đã hủy, khi xem tab Đã hủy, thì mỗi dòng hiện lý do hủy và ngày hủy.
- **AC-12 (Trường hợp biên):** Với điều kiện tài khoản chưa có lịch nào (hoặc tab đang chọn trống), khi xem, thì hiện
  thông báo trống kèm nút "Đặt lịch khám" dẫn tới form đặt lịch hiện có.
- **AC-13 (Luồng chính):** Với điều kiện đang ở trang "Lịch hẹn", khi bấm "Đặt lịch mới", thì mở form đặt lịch hiện có;
  đặt thành công xong lịch mới xuất hiện trong tab Sắp tới.
- **AC-14 (Luồng chính):** Với điều kiện lịch đặt trên web từ sau khi task này chạy, bởi tài khoản cho người không thuộc
  tài khoản, khi lưu lịch, thì hệ thống ghi nhận tài khoản đã đặt để lịch hiện ở AC-04(b). Lịch đặt cho người khác trước
  khi có task này không hiện (GĐ-02).

### Hủy lịch

- **AC-15 (Luồng chính):** Với điều kiện lịch "Đã đặt", giờ hẹn (hoặc đầu buổi nếu chưa xếp giờ) còn cách hiện tại ít nhất
  số giờ theo cài đặt `booking.cancel_before_hours` (mặc định 2), khi bấm "Hủy lịch", chọn/nhập lý do và xác nhận, thì lịch
  chuyển "Đã hủy", lưu lý do, giờ đó trở lại trống cho người khác đặt; lịch chuyển sang tab Đã hủy và số lịch chờ của SĐT
  giảm đi một.
- **AC-16 (Trường hợp biên):** Với điều kiện lịch "Đã đặt" nhưng còn ít hơn số giờ theo cài đặt trước giờ hẹn, khi xem thẻ
  lịch, thì nút "Hủy lịch" bị khóa kèm dòng "Chỉ hủy được trước giờ hẹn N giờ. Vui lòng gọi phòng khám."; gọi API hủy thì
  bị từ chối với thông báo tương tự.
- **AC-17 (Trường hợp biên):** Với điều kiện lịch không ở trạng thái "Đã đặt" (đã check-in, đang khám, đã khám, vắng mặt,
  đã hủy), khi xem, thì không có nút "Hủy lịch"; gọi API hủy thì bị từ chối.
- **AC-18 (Trường hợp biên):** Với điều kiện lịch không thuộc phạm vi AC-04 của tài khoản (lịch của tài khoản khác), khi
  gọi API hủy hoặc xem lịch đó, thì bị từ chối như không tồn tại; không lộ thông tin lịch.
- **AC-19 (Trường hợp biên):** Với điều kiện để trống lý do (chọn "Khác" mà không nhập), khi xác nhận hủy, thì báo "Nhập lý
  do hủy". Lý do gợi ý: "Bận việc đột xuất", "Đã khỏi bệnh", "Muốn đổi ngày khác", "Khác" (nhập tối đa 200 ký tự).
- **AC-20 (Trường hợp biên):** Với điều kiện lễ tân vừa check-in hoặc hủy lịch đó trong lúc bệnh nhân đang mở hộp xác nhận,
  khi bệnh nhân xác nhận hủy, thì bị từ chối với thông báo "Lịch đã thay đổi trạng thái", danh sách tải lại.

### Lịch sử khám

- **AC-21 (Luồng chính):** Với điều kiện hồ sơ đang chọn có các lượt khám "Đã khám" với bệnh án bác sĩ đã ký, khi mở "Lịch
  sử khám", thì thấy các lượt đó nhóm theo năm (mới nhất trước); mỗi lượt hiện: ngày, buổi, bác sĩ, chuyên khoa, chẩn đoán
  kèm mã ICD-10, số chỉ định cận lâm sàng (không tính chỉ định đã hủy), số loại thuốc trong đơn và trạng thái đơn, ngày tái
  khám (nếu có); nút "Xem hồ sơ".
- **AC-22 (Luồng chính):** Với điều kiện tài khoản có nhiều hồ sơ, khi mở "Lịch sử khám", thì chọn một hồ sơ (mặc định hồ
  sơ bản thân) — không có "Tất cả" vì tóm tắt hồ sơ là của một người; chỉ hồ sơ thuộc tài khoản, không có người được đặt hộ
  ngoài tài khoản.
- **AC-23 (Luồng chính):** Với điều kiện đang xem lịch sử, khi lọc theo chuyên khoa và/hoặc năm, thì chỉ còn lượt khớp;
  danh sách lọc chuyên khoa và năm chỉ gồm giá trị có trong lịch sử của hồ sơ đó.
- **AC-24 (Trường hợp biên):** Với điều kiện lượt khám "Đã khám" nhưng bệnh án chưa ký (hoặc chưa có bệnh án), khi xem
  lịch sử, thì lượt đó không hiện; đến khi bác sĩ ký mới hiện.
- **AC-25 (Trường hợp biên):** Với điều kiện hồ sơ chưa có lượt khám nào đủ điều kiện, khi xem, thì hiện "Chưa có lần khám
  nào" kèm nút "Đặt lịch khám".
- **AC-26 (Luồng chính):** Với điều kiện đang xem lịch sử của một hồ sơ, khi nhìn khung tóm tắt, thì thấy: họ tên, mã bệnh
  nhân, quan hệ, ngày sinh, giới tính, số thẻ BHYT + mức hưởng + hạn dùng, ghi chú dị ứng (làm nổi bật), số lượt khám và
  ngày khám gần nhất. Trường chưa có thì ghi "Chưa cập nhật". Thẻ BHYT đã hết hạn thì ghi "Đã hết hạn" bên cạnh hạn dùng.

### Hồ sơ khám bệnh (một lượt khám)

- **AC-27 (Luồng chính):** Với điều kiện lượt khám đủ điều kiện ở AC-21, khi mở "Xem hồ sơ", thì thấy theo thứ tự:
  (1) nhãn "Bác sĩ đã ký" + thời điểm ký; (2) thông tin lượt khám: bệnh nhân + mã, ngày sinh, giới tính, ngày khám, buổi,
  số thứ tự, bác sĩ, chuyên khoa, phòng, mã lịch, BHYT, dị ứng; (3) sinh hiệu: huyết áp, mạch, nhiệt độ, SpO2, cân nặng;
  (4) triệu chứng/lý do khám; (5) chẩn đoán kèm mã ICD-10; (6) cận lâm sàng; (7) đơn thuốc; (8) lời dặn; (9) hẹn tái khám.
- **AC-28 (Trường hợp biên):** Với điều kiện một mục không có dữ liệu (không đo sinh hiệu nào, không có chỉ định, không kê
  đơn, không lời dặn, không hẹn tái khám), khi xem, thì mục sinh hiệu chỉ hiện chỉ số có giá trị; các mục khác hiện câu
  ngắn "Không có …" thay vì ẩn hẳn, để bệnh nhân biết là bác sĩ không chỉ định chứ không phải lỗi.
- **AC-29 (Luồng chính):** Với điều kiện có chỉ định cận lâm sàng đã có kết quả, khi xem mục cận lâm sàng, thì mỗi chỉ định
  hiện tên dịch vụ, thời điểm có kết quả, kết luận dạng chữ; nếu có chỉ số thì hiện bảng: chỉ số, kết quả, đơn vị, khoảng
  tham chiếu, đánh giá bằng chữ "Cao" / "Thấp" / "Bình thường" (không chỉ dùng màu); chỉ số không có khoảng tham chiếu thì
  để trống cột đánh giá.
- **AC-30 (Trường hợp biên):** Với điều kiện chỉ định chưa có kết quả, khi xem, thì hiện tên dịch vụ kèm "Chờ kết quả";
  chỉ định đã hủy không hiện.
- **AC-31 (Luồng chính):** Với điều kiện chỉ định có file kết quả (ảnh/PDF), khi bấm "Xem ảnh kết quả", thì file mở được
  với đúng bệnh nhân của tài khoản; liên kết file không dùng được bởi người khác khi không đăng nhập vào tài khoản này
  (liên kết tạm, hết hạn sau thời gian ngắn).
- **AC-32 (Luồng chính):** Với điều kiện đơn thuốc đã ký hoặc đã phát, khi xem mục đơn thuốc, thì hiện mã đơn quốc gia
  (nếu có), trạng thái ("Đã kê" / "Đã phát thuốc" + ngày phát), và mỗi dòng thuốc: tên thuốc + hàm lượng, dạng bào chế,
  cách dùng, số ngày, số lượng + đơn vị. Dòng có thuốc thay thế đã được đồng ý thì hiện tên thuốc thay thế kèm ghi chú "thay
  thế"; thay thế đang chờ hoặc bị từ chối thì hiện thuốc gốc.
- **AC-33 (Trường hợp biên):** Với điều kiện đơn thuốc còn ở trạng thái nháp, khi xem, thì coi như không kê đơn (AC-28).
- **AC-34 (Luồng chính):** Với điều kiện bệnh án có ngày tái khám, khi xem mục hẹn tái khám, thì hiện ngày; nếu hồ sơ đó đã
  có lịch "Đã đặt" vào đúng ngày tái khám thì hiện mã lịch dẫn sang trang Lịch hẹn, nếu chưa có và ngày tái khám chưa qua
  thì có nút "Đặt lịch tái khám" mở form đặt lịch hiện có.
- **AC-35 (Trường hợp biên):** Với điều kiện bệnh án thuộc hồ sơ không nằm trong tài khoản, chưa ký, hoặc mã lượt khám
  không tồn tại, khi mở đường dẫn hoặc gọi API hồ sơ khám, thì bị từ chối như không tồn tại ("Không tìm thấy hồ sơ khám").
- **AC-36 (Luồng chính):** Với điều kiện đang xem hồ sơ khám, khi tìm nút sửa, thì không có — trang chỉ đọc.

### Chung

- **AC-37 (Trường hợp biên):** Với điều kiện màn hình hẹp (điện thoại, ≥ 360px), khi xem ba trang, thì bố cục xếp thành một
  cột, bảng xét nghiệm và đơn thuốc cuộn ngang trong khung riêng, nút bấm cao ít nhất 44px.
- **AC-38 (Luồng chính):** Với điều kiện môi trường dev/QA chưa có màn bác sĩ nhập bệnh án, khi chạy migration, thì có dữ
  liệu mẫu cho một tài khoản bệnh nhân mẫu: ít nhất 3 lượt khám đã ký (có/không xét nghiệm, có/không đơn thuốc, một lượt có
  thuốc thay thế), 1 lượt đã khám chưa ký, 1 lịch vắng mặt, 1 lịch đã hủy, 2 lịch sắp tới (một chưa xếp bác sĩ), một hồ sơ
  người thân. Dữ liệu chạy lại không trùng.

## 4. Ảnh hưởng liên Capability

Full Pipeline, domain chưa có KB — bỏ qua phần capability. Ghi chú hồi quy cho QA:

- Đặt lịch web khi tài khoản đặt cho người khác (AC-14) thay đổi việc lưu lịch: chạy lại test đặt lịch web
  (`WebBookingController` → `AppointmentService`) cho cả khách, bản thân và người khác.
- Hủy lịch của bệnh nhân dùng chung trạng thái và giới hạn lịch chờ với hủy của lễ tân (`ReceptionAppointmentController`
  `/appointments/{id}/cancel`): chạy lại test hủy của lễ tân, danh sách `/admin/bookings`, hàng đợi tiếp đón.
- Cài đặt `booking.cancel_before_hours` lần đầu được dùng trong code; lễ tân vẫn không bị áp hạn này (spec đặt hộ GĐ-03).

## 5. Giả định

- **GĐ-01:** Phạm vi lịch hẹn (user đã chọn): lịch của hồ sơ thuộc tài khoản + lịch tài khoản đã đặt trên web cho người
  khác. Bệnh án chỉ xem được của hồ sơ thuộc tài khoản — AC-04, AC-10, AC-22, AC-35. Người được đặt hộ không tự động thành
  người thân trong tài khoản (giữ GĐ-02 của spec đặt lịch web).
- **GĐ-02:** Lịch đặt cho người khác trước khi task này chạy không có dấu tài khoản đặt nên không hiện; không suy ngược
  theo SĐT người đặt vì một SĐT có thể dùng chung nhiều người — AC-14. Nếu cần hiện lịch cũ thì thêm bước bù dữ liệu.
- **GĐ-03:** Bệnh nhân hủy được cả lịch do lễ tân đặt hộ cho hồ sơ của mình, cùng hạn giờ — AC-15. Bệnh nhân không hủy
  được lịch đã check-in.
- **GĐ-04:** Mốc tính hạn hủy: giờ hẹn nếu đã xếp; chưa xếp giờ thì lấy giờ bắt đầu buổi đã chọn — AC-15, AC-16.
- **GĐ-05:** Hủy lịch do bệnh nhân không tính là vắng mặt, không ảnh hưởng ngưỡng chặn `booking.no_show_block_after`, và
  chưa gửi thông báo cho lễ tân/bác sĩ (chưa có module thông báo chạy được) — lễ tân thấy trạng thái mới trong danh sách.
- **GĐ-06:** Đổi lịch làm ở task sau (user đã chọn); nút "Đổi lịch" trong mockup không xuất hiện ở task này.
- **GĐ-07:** Không có tải PDF và In (user đã chọn) — mockup bỏ hai nút này.
- **GĐ-08:** Bệnh án chỉ hiện khi bác sĩ đã ký; kết quả xét nghiệm chỉ hiện trong hồ sơ của lượt khám đã ký (không xem kết
  quả lẻ trước khi ký) — AC-21, AC-24, AC-29.
- **GĐ-09:** Bệnh nhân xem được ghi chú dị ứng và BHYT nhưng không sửa ở task này ("Cập nhật thông tin hồ sơ" trong mockup
  không làm); sửa vẫn qua quầy lễ tân.
- **GĐ-10:** Lịch sử khám gồm cả lượt khám vãng lai và lượt lễ tân đặt hộ, miễn là của hồ sơ thuộc tài khoản và có bệnh
  án đã ký.
- **GĐ-11:** Hồ sơ đã gộp vào hồ sơ khác (`merged_into`) không hiện riêng trong bộ chọn; lịch và bệnh án của hồ sơ cũ có
  hiện dưới hồ sơ được gộp vào hay không do SA quyết theo cách gộp hiện có — AC-05, AC-22.
- **GĐ-12:** Dữ liệu mẫu (AC-38) là migration Flyway mới, chạy lại không trùng, theo quy ước dữ liệu mẫu của dự án.
- **GĐ-13:** Không phân trang ở giao diện lần này (một bệnh nhân hiếm quá vài chục lượt); tab Đã qua và Đã hủy hiện tối đa
  lịch trong 24 tháng gần nhất. Nếu sai thì thêm "Xem thêm".
