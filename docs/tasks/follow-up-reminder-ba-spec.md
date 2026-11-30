# BA SPEC: Nhắc tái khám

- **Trạng thái:** Đã phê duyệt (Status: Approved)
- **Độ phức tạp:** Trung bình
- **Domain:** emr / notification (khu quản trị `/admin/*`, khu bệnh nhân `/me/*`)

## 1. Tổng quan & Mục tiêu

Khi ký bệnh án, bác sĩ có thể hẹn ngày tái khám (`medical_record.follow_up_date`). Hiện phòng khám không có chỗ nào
tổng hợp những bệnh nhân sắp đến (hoặc đã qua) ngày tái khám mà chưa đặt lịch, nên bệnh nhân dễ bỏ tái khám.

Tính năng mới gồm hai phần:

1. Menu **"Nhắc tái khám"** trong khu quản trị, đứng ngay dưới "Lịch làm việc": danh sách bệnh nhân đến hạn tái khám
   trong khoảng ngày được chọn, kèm thông tin liên hệ và thông tin buổi khám trước, để lễ tân/quản trị gọi điện hoặc gửi
   thông báo.
2. **Chuông thông báo** ở khu bệnh nhân `/me/*`: bệnh nhân có tài khoản nhận thông báo nhắc tái khám khi đăng nhập, có
   nút đi đặt lịch.

Kênh push / Zalo / SMS chưa có hạ tầng, ngoài phạm vi task này.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là quản trị viên hoặc lễ tân, tôi muốn mở menu "Nhắc tái khám" trong khu quản trị, để có một chỗ
  theo dõi bệnh nhân cần tái khám.
- **US-02:** Với vai trò là quản trị viên hoặc lễ tân, tôi muốn xem danh sách bệnh nhân có ngày tái khám trong khoảng
  ngày tôi chọn mà chưa đặt lịch, để biết cần nhắc ai.
- **US-03:** Với vai trò là quản trị viên hoặc lễ tân, tôi muốn thấy thông tin liên hệ và tóm tắt buổi khám trước của
  từng bệnh nhân, để gọi điện nhắc đúng người, đúng nội dung.
- **US-04:** Với vai trò là quản trị viên hoặc lễ tân, tôi muốn gửi thông báo nhắc tái khám cho bệnh nhân đã chọn hoặc
  cho tất cả bệnh nhân có tài khoản trong danh sách, để nhắc nhiều người cùng lúc mà không phải gọi từng người.
- **US-05:** Với vai trò là quản trị viên hoặc lễ tân, tôi muốn biết bệnh nhân nào đã được nhắc và nhắc lúc nào, để không
  làm phiền bệnh nhân bằng thông báo trùng.
- **US-06:** Với vai trò là bệnh nhân, tôi muốn thấy thông báo nhắc tái khám ở khu của mình và đi đặt lịch ngay từ thông
  báo, để không quên lịch tái khám.

## 3. Tiêu chí nghiệm thu (BDD)

### Menu và phân quyền (US-01)

- **AC-01 (Luồng chính):** Với điều kiện quản trị viên đã đăng nhập, khi mở khu quản trị, thì sidebar có mục "Nhắc tái
  khám" đứng ngay dưới "Lịch làm việc"; bấm vào mở trang Nhắc tái khám và mục đó được tô sáng.
- **AC-02 (Luồng chính):** Với điều kiện lễ tân đã đăng nhập, khi mở khu quản trị, thì sidebar có "Lịch hẹn", "Lễ tân"
  và "Nhắc tái khám" (theo thứ tự menu chung); lễ tân mở được trang Nhắc tái khám, các trang khác vẫn bị chặn như hiện
  tại.
- **AC-03 (Phân quyền):** Với điều kiện người đăng nhập là bác sĩ, dược sĩ, bệnh nhân hoặc chưa đăng nhập, khi gọi thẳng
  chức năng xem danh sách hoặc gửi nhắc tái khám, thì bị từ chối (chưa đăng nhập → yêu cầu đăng nhập; sai vai trò → không
  có quyền) và không có thông báo nào được tạo.

### Danh sách đến hạn tái khám (US-02)

- **AC-04 (Luồng chính):** Với điều kiện có bệnh án đã ký có ngày tái khám trong khoảng ngày đang lọc, khi mở trang, thì
  danh sách hiện mỗi bệnh nhân một dòng, sắp theo ngày tái khám tăng dần (cùng ngày thì theo tên).
- **AC-05 (Luồng chính):** Với điều kiện mở trang lần đầu, khi chưa đổi bộ lọc, thì khoảng ngày mặc định là từ hôm nay
  đến hết 7 ngày tới (theo giờ phòng khám).
- **AC-06 (Luồng chính):** Với điều kiện người dùng đổi khoảng ngày (cho phép chọn ngày trong quá khứ), khi áp dụng, thì
  danh sách chỉ gồm bệnh nhân có ngày tái khám nằm trong khoảng đó (tính cả hai đầu). Có lối chọn nhanh "Quá hạn (30 ngày
  qua)" đặt khoảng từ 30 ngày trước đến hôm qua.
- **AC-07 (Luồng chính):** Với điều kiện người dùng nhập từ khoá, khi tìm, thì danh sách lọc theo tên, mã bệnh nhân hoặc
  SĐT (không phân biệt hoa thường, có dấu hay không dấu theo cách các trang quản trị khác đang tìm).
- **AC-08 (Quy tắc):** Với điều kiện bệnh nhân có nhiều bệnh án đã ký, khi xét danh sách, thì chỉ dùng bệnh án đã ký
  **gần nhất** của bệnh nhân đó; nếu bệnh án gần nhất không hẹn tái khám thì bệnh nhân không có trong danh sách (dù bệnh
  án cũ hơn có hẹn).
- **AC-09 (Quy tắc):** Với điều kiện bệnh nhân đã có lịch hẹn chưa huỷ với ngày khám sau ngày của buổi khám trước, khi
  xét danh sách, thì bệnh nhân không có trong danh sách (coi là đã đặt lịch tái khám).
- **AC-10 (Trường hợp biên):** Với điều kiện bệnh án chưa ký, hoặc hồ sơ bệnh nhân đã bị gộp vào hồ sơ khác, khi xét danh
  sách, thì không đưa vào danh sách.
- **AC-11 (Trường hợp biên):** Với điều kiện không có bệnh nhân nào khớp bộ lọc, khi mở trang, thì hiện trạng thái trống
  "Không có bệnh nhân đến hạn tái khám trong khoảng này" và nút gửi bị vô hiệu.
- **AC-12 (Trường hợp biên):** Với điều kiện danh sách dài, khi hiển thị, thì có phân trang; tổng số dòng và số bệnh nhân
  có tài khoản trong toàn bộ kết quả lọc được hiện ở đầu danh sách.

### Thông tin liên hệ và buổi khám trước (US-03)

- **AC-13 (Luồng chính):** Với điều kiện danh sách có dữ liệu, khi xem một dòng, thì thấy:
  - Bệnh nhân: họ tên, mã bệnh nhân, tuổi/giới tính (nếu có).
  - Liên hệ: SĐT trên hồ sơ bệnh nhân; nếu có tài khoản thì thêm email tài khoản (mỗi tài khoản tối đa một hồ sơ, từ
    V26 — không có hồ sơ người thân).
  - Tái khám: ngày hẹn tái khám, kèm nhãn "Quá hạn N ngày" nếu ngày đã qua, "Hôm nay" nếu là hôm nay.
  - Buổi khám trước: ngày khám, bác sĩ, chuyên khoa, chẩn đoán (mã ICD-10 nếu có + chẩn đoán), lời dặn (rút gọn, xem đủ
    khi rê chuột hoặc mở rộng dòng).
  - Trạng thái nhắc: "Chưa nhắc" hoặc "Đã nhắc HH:mm dd/MM/yyyy" (lần gần nhất), kèm số lần nếu nhiều hơn 1.
- **AC-14 (Trường hợp biên):** Với điều kiện bệnh nhân không có tài khoản, khi xem dòng, thì có nhãn "Không có tài khoản –
  liên hệ qua SĐT" và ô chọn của dòng đó bị vô hiệu.

### Gửi thông báo (US-04, US-05)

- **AC-15 (Luồng chính – gửi theo lựa chọn):** Với điều kiện người dùng tích chọn một hoặc nhiều dòng có tài khoản, khi
  bấm "Gửi nhắc (N)" và xác nhận, thì mỗi bệnh nhân được chọn nhận một thông báo nhắc tái khám, dòng đó chuyển sang "Đã
  nhắc <thời điểm>", và hiện thông báo kết quả "Đã gửi N thông báo".
- **AC-16 (Luồng chính – gửi tất cả):** Với điều kiện danh sách có bệnh nhân có tài khoản, khi bấm "Gửi tất cả", thì hộp
  xác nhận hiện số bệnh nhân có tài khoản trong **toàn bộ kết quả lọc** (mọi trang), trong đó bao nhiêu người đã được nhắc
  trước đó; mặc định bỏ qua người đã nhắc (có tuỳ chọn gửi lại cả họ). Xác nhận xong thì gửi và báo số đã gửi / số bỏ qua.
- **AC-17 (Gửi lại):** Với điều kiện trong các dòng tích chọn có bệnh nhân đã được nhắc cho lần hẹn tái khám này, khi bấm
  gửi, thì hộp xác nhận nêu rõ "M bệnh nhân đã được nhắc trước đó, vẫn gửi lại?"; đồng ý thì gửi cho tất cả dòng đã chọn,
  huỷ thì không gửi gì.
- **AC-18 (Quy tắc):** Với điều kiện gửi nhắc, khi tạo thông báo, thì thông báo gửi tới tài khoản chủ hồ sơ bệnh nhân;
  nội dung nêu tên bệnh nhân, ngày hẹn tái khám, bác sĩ và chuyên khoa của buổi khám trước. Mỗi bệnh nhân được chọn một
  thông báo.
- **AC-19 (Quy tắc):** Với điều kiện bệnh nhân có lịch hẹn tái khám mới (bệnh án gần nhất thay đổi hoặc ngày tái khám
  thay đổi), khi xét trạng thái nhắc, thì trạng thái "Đã nhắc" chỉ tính cho lần hẹn tái khám hiện tại, không kéo theo lần
  nhắc của lần hẹn cũ.
- **AC-20 (Trường hợp biên):** Với điều kiện giữa lúc xem danh sách và lúc gửi, một bệnh nhân đã đặt lịch, mất liên kết
  tài khoản hoặc không còn trong diện tái khám, khi gửi, thì bỏ qua bệnh nhân đó (không lỗi cả lô) và kết quả báo số bị
  bỏ qua.
- **AC-21 (Trường hợp biên):** Với điều kiện chưa chọn dòng nào, khi nhìn nút "Gửi nhắc", thì nút bị vô hiệu.

### Chuông thông báo ở khu bệnh nhân (US-06)

- **AC-22 (Luồng chính):** Với điều kiện bệnh nhân đã đăng nhập, khi ở bất kỳ trang nào của khu `/me/*`, thì header có
  biểu tượng chuông; có thông báo chưa đọc thì chuông có huy hiệu số lượng chưa đọc (quá 9 hiện "9+").
- **AC-23 (Luồng chính):** Với điều kiện bệnh nhân bấm chuông, khi danh sách mở ra, thì thấy các thông báo của tài khoản
  mình, mới nhất trước, mỗi thông báo có nội dung, thời điểm nhận, và đánh dấu chưa đọc; thông báo nhắc tái khám có nút
  "Đặt lịch".
- **AC-24 (Luồng chính):** Với điều kiện bệnh nhân mở danh sách thông báo, khi danh sách hiện ra, thì các thông báo đang
  hiện được đánh dấu đã đọc và huy hiệu giảm tương ứng.
- **AC-25 (Luồng chính):** Với điều kiện bệnh nhân bấm "Đặt lịch" trên thông báo nhắc tái khám, khi chuyển trang, thì
  mở luồng đặt lịch hiện có ở chế độ đặt cho chính mình; nếu ngày tái khám chưa qua thì chọn sẵn ngày đó, đã qua thì để
  bệnh nhân tự chọn ngày.
- **AC-26 (Phân quyền):** Với điều kiện bệnh nhân A đăng nhập, khi xem hoặc đánh dấu đọc thông báo, thì chỉ thấy và chỉ
  tác động được thông báo của tài khoản A.
- **AC-27 (Trường hợp biên):** Với điều kiện tài khoản chưa có thông báo nào, khi bấm chuông, thì hiện "Chưa có thông
  báo".
- **AC-28 (Trường hợp biên):** Với điều kiện có thông báo mới được gửi trong lúc bệnh nhân đang mở trang, khi bệnh nhân
  chuyển trang trong khu `/me/*` hoặc quay lại tab, thì huy hiệu cập nhật (không yêu cầu thời gian thực).

## 4. Ảnh hưởng liên Capability

Full Pipeline, chưa có KB cho domain — không áp dụng dependency graph. Điểm chạm đã biết để QA hồi quy:

- Sidebar và chặn trang theo vai trò ở `web/src/features/admin/layout/AdminLayout.tsx` (`MENU`, `RECEPTIONIST_PAGES`):
  hồi quy lễ tân vẫn bị chặn các trang khác, admin vẫn thấy đủ menu.
- Header khu bệnh nhân (`web/src/features/patient/layout`): hồi quy điều hướng các tab hiện có.
- Luồng đặt lịch (nhận hồ sơ và ngày chọn sẵn từ thông báo): hồi quy đặt lịch bình thường không có chọn sẵn.
- Bảng `notification` hiện chưa có code ghi/đọc; blast radius code-level chưa xác định, SA xác nhận.

## 5. Giả định

- **Sửa sau duyệt (Q1, dev phát hiện):** V26 đã bỏ `patient.relation`, mỗi tài khoản tối đa một hồ sơ → bỏ phần
  hồ sơ người thân ở AC-13, AC-18, AC-25. Không đổi nghiệp vụ.

- **GĐ-01:** "Đã đặt lịch tái khám" = có lịch hẹn chưa huỷ với ngày khám sau ngày buổi khám trước, bất kể chuyên khoa
  hay bác sĩ — áp dụng AC-09, AC-20. Nếu sai (chỉ tính cùng chuyên khoa / đúng ngày hẹn) thì sửa AC-09.
- **GĐ-02:** Người đã đặt lịch bị ẩn khỏi danh sách, không hiện kèm nhãn "Đã đặt lịch" — áp dụng AC-09. Nếu muốn thấy
  thì thêm bộ lọc/nhãn.
- **GĐ-03:** Lối chọn nhanh "Quá hạn" lấy 30 ngày qua; người dùng vẫn tự chọn khoảng xa hơn được — AC-06.
- **GĐ-04:** Không giới hạn số lần gửi lại, chỉ bắt xác nhận; không ghi tên người gửi lên màn hình (chỉ thời điểm và số
  lần) — AC-13, AC-17.
- **GĐ-05:** Gửi nhắc chỉ tạo thông báo trong ứng dụng (chuông `/me/*`); không gửi email/SMS/Zalo/push. Thông báo không
  hết hạn và không xoá được ở phía bệnh nhân — AC-18, AC-22..AC-27.
- **GĐ-06:** Nội dung thông báo là mẫu cố định do hệ thống dựng, người gửi không sửa nội dung — AC-18.
- **GĐ-07:** Mở danh sách thông báo là đánh dấu đã đọc hết những thông báo đang hiện, không có thao tác đánh dấu từng cái
  — AC-24.
- **GĐ-08:** Bác sĩ không thấy menu này; bác sĩ xem lịch tái khám của mình là task khác — AC-03.
