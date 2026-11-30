# BA SPEC: Cài đặt > Bảng giá (giá dịch vụ khám và phí chỉ định bác sĩ theo khoa)

- **Trạng thái:** Đã phê duyệt (Status: Approved)
- **Độ phức tạp:** Trung bình
- **Domain:** billing (bảng giá) + booking (đặt lịch)
- **Flow:** C — Modify, Solo

## 1. Tổng quan & Mục tiêu

Phòng khám đã có bảng dữ liệu giá dịch vụ (`service`: phí khám `CONSULT`, cận lâm sàng `LAB`, phụ phí chỉ định bác sĩ
`DESIGNATION_FEE`, có thể gắn chuyên khoa) nhưng chưa có màn hình quản lý, và lịch hẹn luôn ghi phụ phí chỉ định = 0.
Task này:

1. Thêm mục **Bảng giá** trong nhóm menu **Cài đặt** của khu quản trị để Admin khai báo, sửa giá, ngừng/mở lại dịch vụ.
2. Mỗi chuyên khoa có tối đa một mức **phí chỉ định bác sĩ** đang áp dụng; khi khách tự chọn bác sĩ lúc đặt lịch, phí
   này được chốt vào lịch hẹn và hiển thị cho bệnh nhân ngay khi chọn bác sĩ và trên thẻ lịch hẹn.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là Admin, tôi muốn xem bảng giá dịch vụ theo loại và chuyên khoa, để nắm giá đang áp dụng.
- **US-02:** Với vai trò là Admin, tôi muốn thêm, sửa giá, ngừng hoặc mở lại một dịch vụ, để bảng giá luôn đúng thực tế.
- **US-03:** Với vai trò là Admin, tôi muốn đặt phí chỉ định bác sĩ cho từng chuyên khoa, để thu phụ phí khi khách chọn
  đích danh bác sĩ.
- **US-04:** Với vai trò là bệnh nhân (hoặc khách đặt lịch trên web), tôi muốn thấy phụ phí khi chọn bác sĩ, để quyết định
  có chỉ định bác sĩ hay để phòng khám xếp.
- **US-05:** Với vai trò là lễ tân, tôi muốn khi đặt hộ theo bác sĩ khách chọn thì phụ phí được tính tự động, để không
  phải tra giá thủ công.

## 3. Tiêu chí nghiệm thu (BDD)

### Menu và quyền

- **AC-01 (Luồng chính):** Với điều kiện đăng nhập vai trò ADMIN, khi mở nhóm menu **Cài đặt**, thì thấy mục **Bảng giá**
  (cạnh Trang chủ, Chuyên khoa, Ca làm việc) và mở được trang bảng giá.
- **AC-02 (Phân quyền):** Với điều kiện người dùng không phải ADMIN, khi gọi chức năng xem/thêm/sửa bảng giá quản trị,
  thì bị từ chối (403) và không thấy mục menu.

### Quản lý bảng giá

- **AC-03 (Luồng chính):** Với điều kiện có dữ liệu bảng giá, khi mở trang Bảng giá, thì thấy danh sách gồm tên dịch vụ,
  loại (Phí khám / Cận lâm sàng / Phí chỉ định bác sĩ), chuyên khoa (hoặc "Dùng chung"), giá (định dạng VND), trạng thái
  (Đang áp dụng / Ngừng); lọc được theo loại, chuyên khoa và tìm theo tên.
- **AC-04 (Luồng chính):** Với điều kiện Admin nhập tên, loại, chuyên khoa (tùy chọn), giá hợp lệ, khi lưu dịch vụ mới,
  thì dịch vụ xuất hiện trong danh sách với trạng thái Đang áp dụng.
- **AC-05 (Dữ liệu không hợp lệ):** Với điều kiện thiếu tên, tên quá 200 ký tự, thiếu loại, giá âm, giá không phải số
  nguyên hoặc vượt 999.999.999.999 đ, khi lưu, thì báo lỗi ngay tại trường tương ứng và không lưu.
- **AC-06 (Phí chỉ định bắt buộc có khoa):** Với điều kiện loại là Phí chỉ định bác sĩ mà không chọn chuyên khoa, khi
  lưu, thì báo lỗi "Phí chỉ định phải gắn với một chuyên khoa".
- **AC-07 (Mỗi khoa một phí chỉ định):** Với điều kiện chuyên khoa X đã có một phí chỉ định đang áp dụng, khi thêm mới
  hoặc mở lại một phí chỉ định khác cho X, thì bị từ chối với thông báo "Chuyên khoa này đã có phí chỉ định đang áp dụng";
  khi đổi giá của chính phí đó thì lưu được.
- **AC-08 (Trùng tên):** Với điều kiện đã có dịch vụ đang áp dụng cùng tên (không phân biệt hoa thường, bỏ khoảng trắng
  đầu cuối) trong cùng loại và cùng chuyên khoa, khi thêm hoặc sửa thành tên đó, thì báo lỗi trùng tên.
- **AC-09 (Ngừng / mở lại):** Với điều kiện dịch vụ đang áp dụng, khi Admin ngừng, thì trạng thái thành Ngừng, dịch vụ
  vẫn còn trong danh sách (không xóa) và các lịch hẹn, hóa đơn, chỉ định cận lâm sàng cũ vẫn giữ nguyên giá đã ghi; khi mở
  lại thì kiểm lại AC-07, AC-08.
- **AC-10 (Chuyên khoa ngừng hoạt động):** Với điều kiện chuyên khoa đã ngừng hoạt động, khi chọn chuyên khoa cho dịch
  vụ mới, thì chuyên khoa đó không có trong danh sách chọn; dịch vụ cũ đã gắn khoa đó vẫn hiển thị tên khoa.

### Áp phí chỉ định vào lịch hẹn

- **AC-11 (Luồng chính — khách tự đặt):** Với điều kiện chuyên khoa của bác sĩ có phí chỉ định đang áp dụng P, khi
  bệnh nhân (web/app) hoặc khách vãng lai trên web đặt lịch có chọn bác sĩ, thì lịch hẹn ghi là chỉ định và phụ phí = P.
- **AC-12 (Lễ tân đặt hộ):** Với điều kiện như AC-11, khi lễ tân tạo lịch hẹn với "Bác sĩ khách chỉ định", thì phụ phí
  = P.
- **AC-13 (Không tính phí):** Với điều kiện lịch không do khách chọn bác sĩ — không chọn bác sĩ (phòng khám xếp), lễ tân
  gán bác sĩ lúc check-in, khách vãng lai tại quầy, đổi bác sĩ do phòng khám, hoặc lịch tái khám tạo từ yêu cầu của bác
  sĩ — khi lưu, thì phụ phí = 0.
- **AC-14 (Khoa chưa khai báo):** Với điều kiện chuyên khoa của bác sĩ không có phí chỉ định đang áp dụng (chưa khai báo
  hoặc đã ngừng), khi đặt lịch có chọn bác sĩ, thì phụ phí = 0 và giao diện không hiện dòng phụ phí.
- **AC-15 (Chốt giá):** Với điều kiện lịch hẹn đã ghi phụ phí P, khi Admin đổi giá hoặc ngừng phí chỉ định của khoa,
  thì phụ phí của lịch hẹn đã đặt không đổi.
- **AC-16 (Đổi lịch):** Với điều kiện bệnh nhân đổi lịch, khi lịch mới có chọn bác sĩ, thì phụ phí tính lại theo mức
  đang áp dụng của khoa bác sĩ mới tại thời điểm đổi; khi lịch mới không chọn bác sĩ, thì phụ phí = 0.

### Hiển thị cho bệnh nhân

- **AC-17 (Lúc chọn bác sĩ):** Với điều kiện khoa của bác sĩ có phí chỉ định P > 0, khi khách chọn bác sĩ trong form đặt
  lịch (trang chủ / khu bệnh nhân, kể cả form đổi lịch), thì form hiện "Phụ phí chỉ định bác sĩ: P" trước khi xác nhận;
  bỏ chọn bác sĩ thì dòng này biến mất.
- **AC-18 (Thẻ lịch hẹn):** Với điều kiện lịch hẹn có phụ phí > 0, khi bệnh nhân xem "Lịch hẹn của tôi", thì thẻ lịch
  hiện dòng "Phụ phí chỉ định" với số tiền đã chốt (hành vi đã có, nay có dữ liệu thật).
- **AC-19 (Lễ tân thấy phí):** Với điều kiện lễ tân chọn "Bác sĩ khách chỉ định" mà khoa có phí P > 0, khi tạo lịch, thì
  form hiện phụ phí P để báo khách.

## 4. Ảnh hưởng liên Capability

Domain chưa có KB (`docs/knowledge/medischedule/` chưa tạo) — không có `dependency-graph.yaml`; dùng blast radius code.

- **Capability đang sửa:** billing/price-list (mới có màn quản lý), booking/appointment (gán `designationFee`).
- **Capability có thể bị ảnh hưởng:** lab order và hóa đơn (đọc bảng `service`), khu bệnh nhân (hiển thị phụ phí),
  lễ tân (đặt hộ, check-in), hoa hồng bác sĩ (`DoctorCommission.designatedCount` — chỉ đếm, không đọc phí).
- **Blast radius code-level:** `AppointmentService.assignSchedule` (dùng chung cho `createByGuest`, `createByPatient`,
  `rescheduleByPatient` — hiện đặt `designationFee = 0`), `AppointmentService.createByStaff`, `createFromDoctorRequest`,
  `checkIn`, `walkIn`, `reassignDoctor`; `AppointmentRepository` (truy vấn `designation_fee` cho "Lịch hẹn của tôi");
  web: `features/landing` BookingWidget, `features/patient` (đặt/đổi lịch, `AppointmentCard`),
  `features/admin/booking/BookingCreateDialog`, `features/admin/layout/AdminLayout` (menu).
- **Đề xuất hồi quy cho QA:** đặt lịch web khách/bệnh nhân có và không chọn bác sĩ; lễ tân đặt hộ, check-in, vãng lai,
  đổi bác sĩ; bệnh nhân đổi lịch; tạo lịch từ yêu cầu bác sĩ; danh sách cận lâm sàng/seed `LAB` vẫn hiển thị.

## 5. Giả định

- **GĐ-01:** Chỉ ADMIN quản lý bảng giá; không có lịch sử đổi giá trong task này (cột chú thích "audit_log" để sau) —
  AC-01, AC-02. Nếu sai: thêm vai trò/nhật ký.
- **GĐ-02:** Không xóa cứng dịch vụ, chỉ Ngừng / Mở lại (dịch vụ có thể đã được hóa đơn, chỉ định cận lâm sàng tham
  chiếu) — AC-09. Nếu sai: thêm xóa khi chưa được tham chiếu.
- **GĐ-03:** Ràng buộc "mỗi khoa một mục đang áp dụng" chỉ áp cho Phí chỉ định; Phí khám và Cận lâm sàng có thể nhiều
  mục mỗi khoa (khác tên) — AC-07, AC-08. Nếu sai: thêm ràng buộc tương tự cho Phí khám.
- **GĐ-04:** Phí khám (`CONSULT`) và cận lâm sàng (`LAB`) trong task này chỉ được khai báo; chưa tự áp vào lịch hẹn hay
  hóa đơn (chưa có luồng thu ngân) — US-02. Nếu sai: cần task thu ngân riêng.
- **GĐ-05:** Giá là số nguyên VND, 0 hợp lệ (miễn phí) — AC-05.
- **GĐ-06:** Lịch tái khám tạo từ yêu cầu của bác sĩ không tính phí chỉ định dù lịch ghi là chỉ định (bác sĩ chọn, không
  phải khách) — AC-13. Nếu sai: tính P như AC-12.
- **GĐ-07:** Bác sĩ không nhận chỉ định đích danh vẫn theo hành vi chọn bác sĩ hiện có; task không đổi ai được chọn.
