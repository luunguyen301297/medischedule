# BA SPEC: Bỏ hồ sơ người thân — mỗi tài khoản một hồ sơ bệnh nhân

- **Trạng thái:** Đã phê duyệt
Status: Approved
- **Độ phức tạp:** Trung bình
- **Domain:** patient / booking
- **Flow:** C — Modify (đổi schema bảng `patient`, `appointment` và API contract)

## 1. Tổng quan & Mục tiêu

Hiện một tài khoản bệnh nhân có thể giữ nhiều hồ sơ đi khám: hồ sơ "Bản thân" và hồ sơ người thân (Con, Bố/Mẹ, Khác).
Phòng khám muốn **mỗi bệnh nhân là đúng một hồ sơ**: tài khoản chỉ gắn một hồ sơ của chính chủ, không còn khái niệm
"quan hệ" hay hồ sơ người thân treo dưới tài khoản.

Vẫn giữ chức năng **đặt hộ** trên web, nhưng người được đặt hộ không còn thuộc tài khoản người đặt:

- Có số điện thoại người khám → người đó có **hồ sơ bệnh nhân riêng** (tìm theo SĐT + họ tên, chưa có thì tạo), không gắn
  tài khoản nào.
- Không có số điện thoại → **chưa tạo hồ sơ**, lịch chỉ ghi họ tên người khám; tới quầy check-in thì lễ tân tạo hồ sơ như
  khách vãng lai.

Dữ liệu người thân đang có được tách thành bệnh nhân độc lập, không mất mã BN, lịch hẹn hay bệnh án.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là quản trị viên, tôi muốn hộp "Hồ sơ bệnh nhân" của một tài khoản chỉ hiện tài khoản và một hồ
  sơ đi khám của chính chủ, để thông tin không lẫn với người khác.
- **US-02:** Với vai trò là bệnh nhân đăng nhập, tôi muốn đặt lịch hộ người khác bằng họ tên (và SĐT nếu có), để người
  thân đi khám mà không phải gắn họ vào tài khoản của tôi.
- **US-03:** Với vai trò là lễ tân, tôi muốn check-in lịch đặt hộ chưa có hồ sơ bằng cách nhập thông tin tạo hồ sơ tại
  quầy, để xử lý như khách vãng lai.
- **US-04:** Với vai trò là bệnh nhân đăng nhập, tôi muốn "Lịch hẹn của tôi" vẫn hiện lịch của mình và lịch tôi đã đặt
  hộ, để theo dõi và hủy / đổi lịch như trước.
- **US-05:** Với vai trò là phòng khám, tôi muốn các hồ sơ người thân đang có được tách thành bệnh nhân độc lập, để không
  mất lịch sử khám.

## 3. Tiêu chí nghiệm thu (BDD)

### Hồ sơ của tài khoản

- **AC-01 (Luồng chính):** Với điều kiện tài khoản bệnh nhân đã có hồ sơ, khi quản trị viên mở "Hồ sơ bệnh nhân" ở
  Admin > Tài khoản bệnh nhân, thì hộp chỉ hiện bảng "Tài khoản" và **một** bảng hồ sơ đi khám (mã BN, ảnh, họ tên, ngày
  sinh, giới tính, SĐT, CCCD, địa chỉ, BHYT, dị ứng, nguồn tạo); không có dòng "Quan hệ", không có nhãn quan hệ.
- **AC-02 (Luồng chính):** Với điều kiện đang sửa hồ sơ trong hộp trên, khi quản trị viên lưu, thì tài khoản và hồ sơ được
  cập nhật; không còn nút "Thêm hồ sơ" để thêm hồ sơ thứ hai.
- **AC-03 (Trường hợp biên):** Với điều kiện tài khoản chưa có hồ sơ nào, khi quản trị viên mở hộp, thì thấy "Chưa có hồ
  sơ đi khám"; ở chế độ sửa có nút "Tạo hồ sơ đi khám" (điền sẵn họ tên, SĐT tài khoản), tạo được đúng một hồ sơ.
- **AC-04 (Trường hợp biên):** Với điều kiện tài khoản đã có hồ sơ, khi có yêu cầu tạo thêm hồ sơ cho tài khoản đó (gọi
  API trực tiếp), thì hệ thống từ chối với lỗi "Tài khoản đã có hồ sơ bệnh nhân".
- **AC-05 (Luồng chính):** Với điều kiện bệnh nhân đăng nhập, khi mở trang Lịch sử khám, thì chỉ thấy lịch sử của hồ sơ
  chính mình; không còn bộ chọn hồ sơ / nhãn quan hệ.

### Đặt hộ trên web

- **AC-06 (Luồng chính):** Với điều kiện bệnh nhân đăng nhập chọn đặt cho người khác và nhập họ tên + SĐT hợp lệ, khi
  đặt lịch, thì lịch gắn với hồ sơ bệnh nhân có cùng SĐT và họ tên (chưa có thì tạo mới, nguồn "Khách"), hồ sơ đó **không**
  thuộc tài khoản người đặt.
- **AC-07 (Luồng chính):** Với điều kiện bệnh nhân đăng nhập chọn đặt cho người khác, chỉ nhập họ tên và để trống SĐT,
  khi đặt lịch, thì lịch được tạo **không gắn hồ sơ**, ghi họ tên người khám và SĐT liên lạc là SĐT tài khoản người đặt.
- **AC-08 (Trường hợp biên):** Với điều kiện đặt hộ không SĐT và tài khoản người đặt chưa có SĐT, khi đặt lịch, thì báo
  lỗi yêu cầu cập nhật số điện thoại tài khoản (như đặt cho mình hiện nay).
- **AC-09 (Trường hợp biên):** Với điều kiện đặt hộ có nhập SĐT nhưng sai định dạng, khi đặt lịch, thì báo "Số điện thoại
  gồm 10 số, bắt đầu bằng 0".
- **AC-10 (Luồng chính):** Với điều kiện đặt hộ không SĐT, khi tính giới hạn số lịch chờ, thì tính theo SĐT liên lạc
  (SĐT người đặt).

### Lịch hẹn của tôi

- **AC-11 (Luồng chính):** Với điều kiện tài khoản có lịch của chính mình và lịch đã đặt hộ (có hoặc không hồ sơ), khi mở
  "Lịch hẹn của tôi", thì thấy đủ các lịch; người khám hiện họ tên kèm nhãn "Bản thân" hoặc "Đặt hộ"; bộ lọc người khám
  gồm "Bản thân" và từng người đã đặt hộ.
- **AC-12 (Luồng chính):** Với điều kiện lịch đặt hộ (kể cả lịch không hồ sơ) còn trong hạn, khi người đặt hủy hoặc đổi
  lịch, thì thao tác thành công như hiện tại.

### Tiếp đón tại quầy

- **AC-13 (Luồng chính):** Với điều kiện lịch hôm nay chưa có hồ sơ, khi lễ tân xem danh sách tiếp đón / hàng đợi, thì
  dòng lịch hiện họ tên người khám, SĐT liên lạc và đánh dấu "Chưa có hồ sơ" (không có mã BN).
- **AC-14 (Luồng chính):** Với điều kiện lịch chưa có hồ sơ, khi lễ tân check-in và nhập thông tin bệnh nhân (chọn hồ sơ có
  sẵn theo SĐT hoặc tạo mới như vãng lai), thì lịch được gắn hồ sơ đó rồi mới vào trạng thái Đã check-in và có STT.
- **AC-15 (Trường hợp biên):** Với điều kiện lịch chưa có hồ sơ, khi lễ tân check-in mà không chọn / nhập hồ sơ, thì báo
  lỗi "Chọn hồ sơ bệnh nhân hoặc nhập thông tin tạo hồ sơ mới".
- **AC-16 (Trường hợp biên):** Với điều kiện lịch chưa có hồ sơ, khi lễ tân bấm "Không đến" hoặc hủy, thì thao tác thành
  công mà không cần hồ sơ.

### Dữ liệu cũ

- **AC-17 (Luồng chính):** Với điều kiện DB có hồ sơ quan hệ Con / Bố-Mẹ / Khác thuộc một tài khoản, khi áp migration, thì
  các hồ sơ đó thành bệnh nhân độc lập (không thuộc tài khoản nào), giữ nguyên mã BN, lịch hẹn, bệnh án; lịch hẹn trước đây
  của họ do chủ tài khoản đặt vẫn hiện trong "Lịch hẹn của tôi" của chủ tài khoản dưới nhãn "Đặt hộ".
- **AC-18 (Luồng chính):** Với điều kiện sau migration, khi xem dữ liệu, thì mỗi tài khoản có tối đa một hồ sơ và không còn
  thông tin "quan hệ" ở DB, API, giao diện admin, giao diện bệnh nhân.
- **AC-19 (Trường hợp biên):** Với điều kiện bệnh nhân từng xem lịch sử khám của người thân, khi sau migration mở Lịch sử
  khám, thì không còn thấy lịch sử của người thân (chỉ còn của chính mình).

## 4. Ảnh hưởng liên Capability

- **Capability đang sửa:** hồ sơ bệnh nhân (`patient`).
- **Các capability bị ảnh hưởng:**
  - booking — đặt lịch web cho người khác, "Lịch hẹn của tôi", hủy / đổi lịch, check-in, danh sách tiếp đón, hàng đợi:
    đang JOIN `patient` và đọc `relation`; lịch có thể không có hồ sơ.
  - emr — Lịch sử khám của bệnh nhân (`EmrService` lấy hồ sơ theo tài khoản, `PatientCard.relation`).
  - admin — `PatientProfileDialog`.
- **Blast radius code-level:** `Patient.Relation`, `PatientDtos.PatientProfile/PatientRequest`, `PatientService`
  (`byOwner`, `findOrCreateSelf`, `SELF_EXISTS`), `AppointmentService.createByPatient / myAppointments / checkIn / toMine`,
  `AppointmentRepository` (các query JOIN patient), `DoctorRequestService`, `MedicalRecordRepository`, `EmrService`;
  web `features/admin/staff/{PatientProfileDialog.tsx,api.ts}`, `features/patient/{api.ts,labels.ts,
  components/AppointmentCard.tsx,components/RescheduleDialog.tsx,pages/HistoryPage.tsx,pages/MyAppointmentsPage.tsx}`,
  form đặt lịch phần "đặt cho người khác", trang tiếp đón lễ tân (`features/admin/reception`).
- **Hồi quy cho QA:** đặt lịch khách (không đăng nhập), đặt cho mình, đặt hộ có / không SĐT, Lịch hẹn của tôi (lọc, hủy,
  đổi lịch), check-in lịch đã chỉ định và chưa chỉ định bác sĩ, vãng lai, hàng đợi bác sĩ, Lịch sử khám, admin sửa hồ sơ.

## 5. Giả định

- **GĐ-01:** Lịch không hồ sơ hiện ở mọi danh sách phía nhân viên bằng họ tên người khám + SĐT liên lạc, không mã BN — áp
  dụng AC-13. Nếu sai thì phải chặn lịch không hồ sơ khỏi danh sách nào đó.
- **GĐ-02:** Hồ sơ người thân tách ra giữ `source` cũ và SĐT cũ; không tự gộp với hồ sơ trùng SĐT + họ tên khác — áp
  dụng AC-17. Lễ tân tự gộp nếu cần bằng chức năng gộp hiện có.
- **GĐ-03:** Người đặt hộ không xem được lịch sử khám / bệnh án của người được đặt hộ (như hiện nay với đặt hộ) — áp dụng
  AC-05, AC-19.
- **GĐ-04:** Không thêm cơ chế tự gán hồ sơ khách (cùng SĐT) vào tài khoản khi đăng ký — giữ như hiện tại, task này không
  đụng tới. Hồ sơ tài khoản vẫn tạo lúc đặt lịch cho mình lần đầu hoặc do admin tạo.
- **GĐ-05:** Nhãn hiển thị người khám trong "Lịch hẹn của tôi": "Bản thân" cho hồ sơ của tài khoản, "Đặt hộ" cho mọi lịch
  còn lại — áp dụng AC-11.
