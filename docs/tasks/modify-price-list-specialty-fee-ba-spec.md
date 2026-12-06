# BA SPEC: Bảng giá — gộp phí khám và phí chỉ định bác sĩ theo chuyên khoa

- **Trạng thái:** Đã phê duyệt (Status: Approved)
- **Độ phức tạp:** Trung bình
- **Domain:** billing (bảng giá)
- **Flow:** C — Modify, Phiên task
- **Nền:** `docs/tasks/price-list-ba-spec.md` (đã duyệt). Spec này chỉ ghi phần thay đổi; AC-11..AC-19 của spec nền
  (áp phí chỉ định vào lịch hẹn, hiển thị cho bệnh nhân/lễ tân) giữ nguyên.

## 1. Tổng quan & Mục tiêu

Hiện mỗi chuyên khoa có hai mục rời trong Bảng giá: "Phí khám <khoa>" (loại Phí khám) và "Phí chỉ định bác sĩ <khoa>"
(loại Phí chỉ định bác sĩ). Admin phải tìm và sửa từng dòng, dễ sót khoa hoặc sửa lệch một trong hai giá.

Task này gộp hai giá về **một dòng cho mỗi chuyên khoa**, có hai cột giá: **Phí khám** và **Phí chỉ định bác sĩ**, sửa
trong cùng một form. Cận lâm sàng và các phí khám dùng chung (không gắn khoa) chuyển sang tab riêng, giữ cách quản lý
như hiện tại. Mỗi khoa chỉ còn đúng một phí khám đang áp dụng (như phí chỉ định đã có).

## 2. Danh sách User Stories

- **US-01:** Với vai trò là Admin, tôi muốn thấy mỗi chuyên khoa trên một dòng kèm phí khám và phí chỉ định bác sĩ, để
  nắm giá của khoa trong một lần nhìn và biết khoa nào chưa khai báo giá.
- **US-02:** Với vai trò là Admin, tôi muốn sửa cả hai giá của một khoa trong cùng một form và lưu một lần, để hai giá
  không bị lệch nhau do lưu dở.
- **US-03:** Với vai trò là Admin, tôi muốn để trống một giá để khoa không thu khoản đó, để không phải tìm công tắc ngừng
  riêng.
- **US-04:** Với vai trò là Admin, tôi muốn quản lý cận lâm sàng và phí dùng chung ở tab riêng, để danh sách theo khoa
  không bị lẫn dịch vụ khác.

## 3. Tiêu chí nghiệm thu (BDD)

### Bố cục trang

- **AC-01 (Luồng chính):** Với điều kiện đăng nhập ADMIN, khi mở Cài đặt > Bảng giá, thì trang có hai tab: **Theo
  chuyên khoa** (mở mặc định) và **Dịch vụ khác**. Quyền giữ như spec nền (AC-01, AC-02): không phải ADMIN thì không thấy
  menu và bị từ chối 403.

### Tab Theo chuyên khoa

- **AC-02 (Luồng chính — danh sách):** Với điều kiện có các chuyên khoa đang hoạt động, khi mở tab Theo chuyên khoa, thì
  mỗi khoa đang hoạt động hiện đúng một dòng gồm: tên khoa, Phí khám, Phí chỉ định bác sĩ (định dạng VND), nút Sửa; sắp
  theo tên khoa (thứ tự tiếng Việt).
- **AC-03 (Khoa chưa khai báo):** Với điều kiện khoa chưa có phí khám hoặc phí chỉ định đang áp dụng, khi xem danh sách,
  thì ô tương ứng hiện "Chưa khai báo" (ô trống có chữ, không phải 0 đ) và khoa vẫn có dòng để Admin điền.
- **AC-04 (Khoa đã ngừng hoạt động):** Với điều kiện khoa đã ngừng hoạt động nhưng còn phí khám hoặc phí chỉ định đang áp
  dụng, khi xem danh sách, thì khoa vẫn hiện, kèm nhãn "Khoa đã ngừng"; khoa đã ngừng và không còn giá đang áp dụng thì
  không hiện.
- **AC-05 (Tìm kiếm):** Với điều kiện danh sách có nhiều khoa, khi gõ vào ô tìm theo tên khoa, thì chỉ còn các khoa có
  tên chứa từ khóa (không phân biệt hoa thường).
- **AC-06 (Sửa — luồng chính):** Với điều kiện Admin bấm Sửa trên dòng khoa X, khi form mở, thì form hiện tên khoa X (chỉ
  đọc) và hai ô giá điền sẵn giá đang áp dụng (ô trống nếu chưa khai báo); Admin sửa một hoặc cả hai ô rồi bấm Lưu thì
  cả hai giá được lưu cùng lúc và dòng khoa cập nhật ngay.
- **AC-07 (Lưu nguyên khối):** Với điều kiện một trong hai giá không lưu được (dữ liệu không hợp lệ hoặc lỗi hệ thống),
  khi bấm Lưu, thì không giá nào bị thay đổi và form báo lỗi; không có trường hợp chỉ một giá được lưu.
- **AC-08 (Đổi giá):** Với điều kiện khoa X đang có phí khám P1 (hoặc phí chỉ định P2), khi Admin đổi sang giá mới và
  lưu, thì giá mới thay cho giá cũ của chính mục đó; khoa X vẫn chỉ có một phí khám và một phí chỉ định đang áp dụng.
- **AC-09 (Để trống = không thu):** Với điều kiện khoa X đang có giá ở một ô, khi Admin xóa trống ô đó và lưu, thì khoản
  đó của khoa X thành "Chưa khai báo"; mục giá cũ được ngừng (không xóa) để lịch hẹn, hóa đơn cũ vẫn giữ giá đã ghi.
  Riêng phí chỉ định để trống thì lịch đặt có chọn bác sĩ của khoa X tính phụ phí 0 (như AC-14 spec nền).
- **AC-10 (Điền lại sau khi trống):** Với điều kiện ô giá của khoa X đang "Chưa khai báo", khi Admin nhập giá và lưu,
  thì khoa X có lại khoản đó với giá vừa nhập, trạng thái đang áp dụng.
- **AC-11 (Giá 0 khác trống):** Với điều kiện Admin nhập 0, khi lưu, thì ô hiện "0 đ" (miễn phí, đã khai báo), khác với
  "Chưa khai báo". Với phí chỉ định, 0 và trống cùng cho phụ phí 0 khi đặt lịch.
- **AC-12 (Giá không hợp lệ):** Với điều kiện ô giá âm, không phải số nguyên hoặc vượt 999.999.999.999 đ, khi lưu, thì
  báo lỗi tại ô đó và không lưu giá nào.
- **AC-13 (Tên mục tự sinh):** Với điều kiện lưu giá cho khoa X lần đầu (chưa từng có mục), khi lưu, thì mục được đặt
  tên "Phí khám <tên khoa X>" / "Phí chỉ định bác sĩ <tên khoa X>"; Admin không phải nhập tên trên tab này.
- **AC-14 (Chốt giá lịch hẹn):** Với điều kiện lịch hẹn đã ghi phụ phí chỉ định P, khi Admin đổi hoặc để trống phí chỉ
  định của khoa, thì phụ phí của lịch đã đặt không đổi (giữ AC-15 spec nền).
- **AC-15 (Hai Admin cùng sửa):** Với điều kiện hai Admin cùng mở form của khoa X, khi cả hai lưu, thì khoa X vẫn chỉ có
  tối đa một phí khám và một phí chỉ định đang áp dụng (người lưu sau thắng hoặc bị báo lỗi "dữ liệu đã thay đổi, tải lại"
  — không bao giờ sinh hai mục đang áp dụng).

### Mỗi khoa một phí khám

- **AC-16 (Ràng buộc mới):** Với điều kiện khoa X đã có phí khám đang áp dụng, khi có thao tác nào tạo thêm hoặc mở lại
  một phí khám khác gắn khoa X, thì bị từ chối với thông báo "Chuyên khoa này đã có phí khám đang áp dụng" (giống AC-07
  spec nền cho phí chỉ định).
- **AC-17 (Dữ liệu cũ đang trùng):** Với điều kiện trước khi triển khai, khoa X có nhiều phí khám đang áp dụng, khi triển
  khai bản mới, thì khoa X giữ lại mục được tạo gần nhất, các mục còn lại chuyển sang Ngừng (không xóa); không khoa nào
  còn hơn một phí khám đang áp dụng.

### Tab Dịch vụ khác

- **AC-18 (Luồng chính):** Với điều kiện mở tab Dịch vụ khác, khi xem danh sách, thì thấy các mục Cận lâm sàng (gắn khoa
  hoặc dùng chung) và các Phí khám dùng chung (không gắn khoa), với đủ cột, bộ lọc, thêm, sửa, ngừng / mở lại như trang
  Bảng giá hiện tại (AC-03..AC-10 spec nền). Phí khám gắn khoa và phí chỉ định bác sĩ không hiện ở tab này.
- **AC-19 (Không tạo nhầm loại):** Với điều kiện thêm hoặc sửa mục trên tab Dịch vụ khác, khi chọn loại, thì chỉ chọn
  được Cận lâm sàng hoặc Phí khám; chọn Phí khám thì không chọn được chuyên khoa (dùng chung). Loại Phí chỉ định bác sĩ
  không có trong lựa chọn — phí khám theo khoa và phí chỉ định chỉ sửa ở tab Theo chuyên khoa.

### Không đổi

- **AC-20 (Phía bệnh nhân/lễ tân):** Với điều kiện khoa có phí chỉ định đang áp dụng P, khi khách hoặc lễ tân đặt lịch có
  chọn bác sĩ, thì hành vi như AC-11..AC-19 spec nền (phụ phí P hiện khi chọn bác sĩ và được chốt vào lịch hẹn).

## 4. Ảnh hưởng liên Capability

Domain chưa có KB (`docs/knowledge/` chỉ có `rules/`) — dùng blast radius code.

- **Capability đang sửa:** billing/price-list (màn quản lý + ràng buộc phí khám theo khoa).
- **Capability có thể bị ảnh hưởng:** booking/appointment (đọc phí chỉ định đang áp dụng khi đặt lịch), trang chủ/khu
  bệnh nhân/lễ tân (đọc danh sách phí chỉ định công khai), lab order và hóa đơn (tham chiếu bảng `service`).
- **Blast radius code-level:** `PriceListService` (`list`, `create`, `update`, `setActive`, `designationFee`,
  `designationFees`, `checkUnique`), `AdminPriceListController` (`/api/admin/services`), `PublicPriceController`
  (`/api/public/designation-fees` — không đổi đầu ra), `MedicalServiceRepository`; `AppointmentService` (gọi
  `prices.designationFee` khi đặt/đổi lịch); migration `V28__service_price_list.sql` (index unique phí chỉ định);
  web: `features/admin/pricing/PriceListPage.tsx`, `features/admin/pricing/api.ts`, `features/landing/useDesignationFee.ts`
  (người dùng phí chỉ định công khai).
- **Đề xuất hồi quy cho QA:** đặt lịch web có/không chọn bác sĩ ở khoa có và không có phí chỉ định (kể cả sau khi để
  trống phí chỉ định); lễ tân đặt hộ "bác sĩ khách chỉ định"; bệnh nhân đổi lịch; tab Dịch vụ khác: thêm/sửa/ngừng/mở
  lại cận lâm sàng và phí khám dùng chung; mở lại một phí khám cũ của khoa đã có phí khám.

## 5. Giả định

- **GĐ-01:** Tab Theo chuyên khoa không có công tắc Đang áp dụng / Ngừng; để trống ô = ngừng mục giá, nhập lại = áp dụng
  lại — AC-09, AC-10. Nếu sai: thêm công tắc riêng cho từng giá.
- **GĐ-02:** Các mục giá đã ngừng của khoa (giá cũ, mục trùng bị ngừng ở AC-17) không hiển thị ở tab nào; chưa có màn
  lịch sử giá — AC-04, AC-17, AC-18. Nếu sai: thêm chế độ "hiện mục đã ngừng" hoặc lịch sử giá.
- **GĐ-03:** Đổi tên khoa không tự đổi tên các mục giá đã tạo; tên mục chỉ dùng hiển thị nội bộ, tab Theo chuyên khoa
  hiện tên khoa hiện hành — AC-13. Nếu sai: đồng bộ tên mục khi đổi tên khoa.
- **GĐ-04:** Phí khám theo khoa vẫn chỉ được khai báo, chưa tự áp vào lịch hẹn hay hóa đơn (giữ GĐ-04 spec nền). Nếu
  sai: cần task thu ngân riêng.
- **GĐ-05:** Không có thao tác "Thêm khoa" trên tab Theo chuyên khoa; khoa mới tạo ở Cài đặt > Chuyên khoa tự hiện dòng
  "Chưa khai báo" — AC-02, AC-03.
- **GĐ-06:** Chuyên khoa đã ngừng vẫn sửa / để trống giá được trên dòng của nó (để dọn giá), nhưng không thêm được giá
  cho khoa đã ngừng nếu ô đang trống — AC-04. Nếu sai: khóa hẳn dòng khoa đã ngừng.
