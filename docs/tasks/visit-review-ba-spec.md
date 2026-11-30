# BA SPEC: Đánh giá lượt khám và bỏ cụm lọc Lịch sử khám

- **Trạng thái:** Đã phê duyệt
- **Status:** Approved
- **Độ phức tạp:** Trung bình
- **Domain:** Bệnh nhân — lịch sử khám (patient), Bệnh án (emr)

## 1. Tổng quan & Mục tiêu

Trang "Lịch sử khám" (`/me/history`) của bệnh nhân hiện có cụm lọc Chuyên khoa / Năm. Mỗi bệnh nhân chỉ có ít lượt
khám, danh sách đã nhóm theo năm nên cụm lọc chiếm chỗ mà ít giá trị — bỏ đi.

Phòng khám cần biết bệnh nhân hài lòng thế nào với từng lượt khám để cải thiện dịch vụ và theo dõi chất lượng bác sĩ.
Bệnh nhân được đánh giá mỗi lượt khám đã hoàn tất theo hai phần: **dịch vụ** (phòng khám nói chung: chờ đợi, tiếp đón,
cơ sở vật chất) và **bác sĩ** đã khám lượt đó. Đánh giá chỉ dùng nội bộ; màn xem/thống kê cho Admin làm ở task sau, task
này chỉ cần dữ liệu được lưu đầy đủ để task đó dùng.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là bệnh nhân, tôi muốn danh sách lượt khám hiện thẳng không qua cụm lọc, để trang gọn và
  dễ xem.
- **US-02:** Với vai trò là bệnh nhân, tôi muốn chấm sao cho dịch vụ và cho bác sĩ của một lượt khám, kèm nhận xét nếu
  muốn, để phòng khám biết trải nghiệm của tôi.
- **US-03:** Với vai trò là bệnh nhân, tôi muốn xem lại đánh giá mình đã gửi cho từng lượt khám, để biết lượt nào đã
  đánh giá, lượt nào chưa.
- **US-04:** Với vai trò là quản lý phòng khám, tôi muốn mỗi đánh giá gắn với đúng lượt khám, bác sĩ và thời điểm gửi,
  để sau này thống kê được theo bác sĩ và theo thời gian.

## 3. Tiêu chí nghiệm thu (BDD)

**Bỏ cụm lọc**

- **AC-01 (Luồng chính):** Với điều kiện bệnh nhân có hồ sơ và có lượt khám, khi mở `/me/history`, thì trang không còn
  ô "Chuyên khoa" và "Năm"; mọi lượt khám hiện ra, nhóm theo năm, mới nhất trước (như hiện nay khi chọn "Tất cả").
- **AC-02 (Trường hợp biên):** Với điều kiện bệnh nhân có hồ sơ nhưng chưa có lượt khám, khi mở trang, thì hiện
  "Chưa có lần khám nào" kèm nút "Đặt lịch khám" (giữ nguyên); thông báo "Không có lượt khám khớp bộ lọc" không còn.

**Gửi đánh giá**

- **AC-03 (Luồng chính):** Với điều kiện lượt khám có trong Lịch sử khám, chưa được đánh giá và ngày khám cách hôm nay
  không quá 30 ngày, khi bệnh nhân xem lượt đó, thì có nút "Đánh giá".
- **AC-04 (Luồng chính):** Với điều kiện bệnh nhân bấm "Đánh giá", khi hộp đánh giá mở ra, thì hộp hiện ngày khám, tên
  bác sĩ, chuyên khoa và ba phần: "Dịch vụ phòng khám" (1–5 sao), "Bác sĩ <tên>" (1–5 sao), "Nhận xét" (không bắt buộc,
  tối đa 1000 ký tự, có bộ đếm); kèm dòng nhắc "Đánh giá gửi rồi sẽ không sửa được".
- **AC-05 (Luồng chính):** Với điều kiện đã chọn sao cho cả hai phần, khi bấm "Gửi đánh giá", thì đánh giá được lưu,
  hộp đóng, hiện thông báo "Cảm ơn bạn đã đánh giá", và lượt khám đó chuyển sang hiển thị đánh giá đã gửi (AC-08).
- **AC-06 (Trường hợp biên):** Với điều kiện chưa chọn sao cho dịch vụ hoặc cho bác sĩ, khi bấm "Gửi đánh giá", thì
  không gửi, báo lỗi ngay tại phần còn thiếu ("Vui lòng chọn số sao").
- **AC-07 (Trường hợp biên):** Với điều kiện nhận xét chỉ toàn khoảng trắng, khi gửi, thì coi như không có nhận xét;
  nhận xét có nội dung được lưu sau khi bỏ khoảng trắng hai đầu.
- **AC-07b (Trường hợp biên):** Với điều kiện máy chủ từ chối hoặc mất kết nối khi gửi (ví dụ hộp mở từ trước rồi quá
  hạn, hoặc đã đánh giá ở tab khác), khi bấm "Gửi đánh giá", thì hộp vẫn mở, giữ nguyên sao và nhận xét đã nhập, hiện
  thông báo lỗi của máy chủ; danh sách được tải lại để phản ánh trạng thái mới.

**Xem đánh giá đã gửi**

- **AC-08 (Luồng chính):** Với điều kiện lượt khám đã được đánh giá, khi bệnh nhân xem Lịch sử khám, thì lượt đó hiện
  số sao dịch vụ, số sao bác sĩ (chỉ đọc) và nhận xét nếu có; không còn nút "Đánh giá", không có nút sửa hay xoá.
- **AC-09 (Trường hợp biên):** Với điều kiện lượt khám chưa đánh giá và ngày khám đã quá 30 ngày, khi xem Lịch sử khám,
  thì không có nút "Đánh giá"; lượt khám vẫn hiển thị bình thường, không có dòng nhắc nào về đánh giá.

**Ràng buộc phía máy chủ** (đúng cả khi gọi API trực tiếp, không qua giao diện)

- **AC-10 (Trường hợp biên):** Với điều kiện lượt khám đã có đánh giá, khi gửi đánh giá lần nữa (kể cả hai yêu cầu gửi
  gần như đồng thời), thì chỉ một đánh giá được lưu; yêu cầu còn lại bị từ chối với thông báo "Lượt khám này đã được
  đánh giá".
- **AC-11 (Trường hợp biên):** Với điều kiện ngày khám đã quá 30 ngày, khi gửi đánh giá, thì bị từ chối với thông báo
  "Đã quá thời hạn đánh giá (30 ngày sau ngày khám)".
- **AC-12 (Trường hợp biên):** Với điều kiện lượt khám không thuộc hồ sơ của tài khoản đang đăng nhập, hoặc chưa hoàn
  tất / chưa có bệnh án bác sĩ đã ký (tức không nằm trong Lịch sử khám), khi gửi đánh giá, thì bị từ chối và không lộ
  thông tin lượt khám đó (trả "không tìm thấy" như với lượt khám không tồn tại).
- **AC-13 (Trường hợp biên):** Với điều kiện số sao ngoài khoảng 1–5, thiếu một trong hai điểm, hoặc nhận xét dài quá
  1000 ký tự, khi gửi, thì bị từ chối kèm lỗi theo từng trường.
- **AC-14 (Phân quyền):** Với điều kiện người gọi không phải bệnh nhân (Admin, bác sĩ, lễ tân, dược sĩ) hoặc chưa đăng
  nhập, khi gọi API gửi đánh giá, thì bị từ chối.

**Dữ liệu cho thống kê sau này**

- **AC-15 (Luồng chính):** Với điều kiện đánh giá được lưu, thì bản ghi có: lượt khám, bệnh nhân, bác sĩ đã khám lượt
  đó (ghi tại thời điểm gửi), điểm dịch vụ, điểm bác sĩ, nhận xét, thời điểm gửi.

## 4. Ảnh hưởng liên Capability

Bỏ qua — Full Pipeline, tính năng mới; repo chưa có KB domain. Ghi chú cho QA: trang Lịch sử khám
(`web/src/features/patient/pages/HistoryPage.tsx`) và API lịch sử khám của module `emr` có thể bị sửa để kèm trạng thái
đánh giá — cần hồi quy AC hiện có của task `patient-history` (danh sách, nhóm năm, tóm tắt hồ sơ, link "Xem hồ sơ").

## 5. Giả định

- **GĐ-01:** "30 ngày sau ngày khám" tính theo ngày lịch giờ Việt Nam: được đánh giá đến hết ngày (ngày khám + 30).
  Ví dụ khám 01/11 thì hạn chót hết ngày 01/12 — áp dụng cho AC-03, AC-09, AC-11. Nếu sai thì chỉ đổi mốc tính.
- **GĐ-02:** Chỗ đánh giá chỉ đặt ở trang Lịch sử khám; trang chi tiết hồ sơ (`/me/records/:id`) và app mobile không
  đổi trong task này — áp dụng cho AC-03, AC-08. Nếu sai thì thêm nút/khối đánh giá vào trang chi tiết.
- **GĐ-03:** "Dịch vụ" là đánh giá chung cho phòng khám ở lượt khám đó (chờ đợi, tiếp đón, cơ sở vật chất), không chấm
  riêng từng dịch vụ cận lâm sàng — áp dụng cho US-02, AC-04.
- **GĐ-04:** Không kiểm duyệt nhận xét và không cho bệnh nhân xoá đánh giá; đánh giá không hiện cho bác sĩ hay người
  ngoài trong task này — áp dụng cho AC-08, AC-14.
- **GĐ-05:** Lượt khám có nhiều bác sĩ tham gia thì đánh giá bác sĩ áp cho bác sĩ phụ trách lượt khám (bác sĩ đang hiển
  thị ở Lịch sử khám) — áp dụng cho AC-04, AC-15.
- **GĐ-06:** Lượt khám đã khám trước khi tính năng ra mắt vẫn đánh giá được nếu còn trong 30 ngày — áp dụng cho AC-03.
