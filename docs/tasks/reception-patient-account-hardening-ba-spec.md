# BA SPEC: Hoàn thiện đồng bộ dữ liệu, chống xung đột và cấp lại mật khẩu tạm tại quầy cho tài khoản bệnh nhân

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Trung bình
- **Domain:** Quản lý hồ sơ bệnh nhân & Tài khoản tại quầy lễ tân (`patient`, `auth`, `booking`, `emr`)

## 1. Tổng quan & Mục tiêu

Sau khi triển khai tính năng Lễ tân cấp tài khoản bệnh nhân bằng số điện thoại (SĐT) với mật khẩu tạm 6 ký tự, quá trình rà soát an toàn dữ liệu phát hiện 4 khoảng trống cần xử lý đồng bộ:

1. **Lệch SĐT đăng nhập khi sửa hồ sơ tại quầy:** Khi lễ tân (hoặc quản trị viên) đổi SĐT/họ tên trên hồ sơ đã liên kết tài khoản, dữ liệu trên hồ sơ thay đổi nhưng tài khoản đăng nhập vẫn giữ SĐT cũ.
2. **Xung đột đồng thời và hồ sơ gia đình dùng chung SĐT:** Hai thao tác tạo tài khoản cùng lúc cho cùng một SĐT chưa chuyển đổi lỗi ràng buộc CSDL sang lỗi nghiệp vụ thống nhất; đồng thời trên giao diện, các hồ sơ người thân dùng chung SĐT với một tài khoản đã tồn tại vẫn hiện nút tạo tài khoản mà chưa báo trước.
3. **Chưa kiểm tra định dạng SĐT chuẩn trên hồ sơ cũ:** Hồ sơ cũ có SĐT sai chuẩn 10 chữ số bắt đầu bằng `0` vẫn có thể được gọi tạo tài khoản.
4. **Lộ địa chỉ email hệ thống nội bộ và thiếu luồng cấp lại mật khẩu tạm:** Các tài khoản tạo bằng SĐT dùng email kỹ thuật nội bộ (`@patient.medischedule.local`) đang bị hiển thị trên màn Nhắc tái khám; đồng thời khi bệnh nhân quên mật khẩu 6 ký tự và không có email thật, lễ tân chưa có chức năng cấp lại mật khẩu tạm tại quầy.

Mục tiêu của bản đặc tả này là khóa chặt tính toàn vẹn dữ liệu giữa hồ sơ bệnh nhân và tài khoản đăng nhập, cải thiện nhận diện SĐT dùng chung trên giao diện, ẩn hoàn toàn email kỹ thuật nội bộ và bổ sung thao tác cấp lại mật khẩu tạm tại quầy.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là **Lễ tân** (hoặc **Quản trị viên**), tôi muốn khi cập nhật họ tên hoặc SĐT của một hồ sơ bệnh nhân đã có tài khoản thì thông tin đăng nhập của tài khoản đó được đồng bộ theo trong cùng một giao dịch, để bệnh nhân luôn đăng nhập được bằng SĐT mới nhất trên hồ sơ.
- **US-02:** Với vai trò là **Lễ tân**, tôi muốn nhìn thấy rõ trên bảng hồ sơ và hộp thoại hồ sơ nhanh nếu SĐT của bệnh nhân chưa có tài khoản nhưng đã được dùng cho một tài khoản khác (ví dụ người thân trong gia đình), để không bấm tạo tài khoản vô ích và biết hướng dẫn khách cung cấp SĐT riêng.
- **US-03:** Với vai trò là **Hệ thống**, tôi muốn kiểm tra chặt định dạng SĐT 10 chữ số hợp lệ và xử lý an toàn xung đột ghi đồng thời khi tạo/cập nhật tài khoản bằng SĐT, để không phát sinh tài khoản sai định dạng hoặc lỗi hệ thống `500`.
- **US-04:** Với vai trò là **Nhân viên phòng khám**, tôi muốn hệ thống không hiển thị các địa chỉ email kỹ thuật nội bộ (`@patient.medischedule.local`) trên giao diện nghiệp vụ (như màn Nhắc tái khám, Hồ sơ bệnh nhân), để tránh nhầm lẫn rằng bệnh nhân có email liên lạc thật.
- **US-05:** Với vai trò là **Lễ tân**, tôi muốn cấp lại mật khẩu tạm 6 ký tự ngẫu nhiên cho hồ sơ bệnh nhân đã có tài khoản ngay tại quầy, để hỗ trợ bệnh nhân quên mật khẩu lấy lại quyền đăng nhập tức thì.

## 3. Tiêu chí nghiệm thu (BDD)

- **AC-01 (Luồng chính — Đồng bộ họ tên và SĐT khi Lễ tân/Admin sửa hồ sơ đã có tài khoản):** Với điều kiện hồ sơ bệnh nhân đã liên kết với một tài khoản bệnh nhân và SĐT mới hợp lệ chưa thuộc tài khoản nào khác, khi Lễ tân cập nhật hồ sơ (tại màn Hồ sơ bệnh nhân, hộp thoại Hồ sơ nhanh, lúc Check-in hoặc lúc Tiếp nhận vãng lai) hoặc Admin cập nhật hồ sơ, thì họ tên và SĐT của tài khoản liên kết được cập nhật khớp với hồ sơ, và bệnh nhân đăng nhập được bằng SĐT mới (SĐT cũ không còn đăng nhập được).
- **AC-02 (Trường hợp biên — Đổi SĐT hồ sơ sang SĐT đã thuộc tài khoản khác):** Với điều kiện hồ sơ bệnh nhân đã liên kết với một tài khoản, khi Lễ tân hoặc Admin đổi SĐT của hồ sơ sang một SĐT đang thuộc về tài khoản khác, thì hệ thống từ chối với lỗi xung đột `PHONE_EXISTS` (`409`) và giữ nguyên toàn bộ dữ liệu cũ của cả hồ sơ lẫn tài khoản.
- **AC-03 (Trường hợp biên — Đổi SĐT cho tài khoản dùng email nội bộ):** Với điều kiện tài khoản liên kết đang mang địa chỉ email kỹ thuật nội bộ (`@patient.medischedule.local`), khi SĐT của hồ sơ được đổi sang SĐT mới thành công theo AC-01, thì email kỹ thuật nội bộ của tài khoản cũng được cập nhật theo SĐT mới để tránh giữ lại SĐT cũ trong trường email nội bộ.
- **AC-04 (Trường hợp biên — Hồ sơ có SĐT sai chuẩn 10 số):** Với điều kiện một hồ sơ bệnh nhân có SĐT trống hoặc không khớp định dạng 10 chữ số bắt đầu bằng `0` (`^0\d{9}$`), khi Lễ tân yêu cầu tạo tài khoản cho hồ sơ đó, thì hệ thống từ chối với mã lỗi `PHONE_INVALID` (hoặc `PHONE_REQUIRED` nếu trống, `400`) và không tạo tài khoản.
- **AC-05 (Trường hợp biên — Tạo tài khoản đồng thời trùng SĐT):** Với điều kiện hai yêu cầu tạo tài khoản cho cùng một SĐT xảy ra đồng thời hoặc SĐT đã thuộc tài khoản khác, khi hệ thống ghi vào CSDL gặp vi phạm ràng buộc duy nhất trên SĐT/email, thì hệ thống luôn trả về lỗi nghiệp vụ `409` (`PHONE_EXISTS` / `EMAIL_EXISTS`) thay vì lỗi hệ thống `500`.
- **AC-06 (Luồng chính — Nhận diện hồ sơ gia đình dùng chung SĐT trên giao diện Lễ tân):** Với điều kiện một hồ sơ bệnh nhân chưa gắn tài khoản riêng nhưng có SĐT đã thuộc về một tài khoản khác trong hệ thống, khi Lễ tân xem danh sách Hồ sơ bệnh nhân hoặc mở hộp thoại Hồ sơ nhanh, thì hệ thống hiển thị nhãn trạng thái **"SĐT đã gắn TK khác"** và vô hiệu hóa nút tạo tài khoản (kèm gợi ý đổi sang SĐT riêng nếu khách muốn tạo tài khoản độc lập).
- **AC-07 (Luồng chính — Ẩn email kỹ thuật nội bộ trên giao diện):** Với điều kiện tài khoản bệnh nhân được tạo bằng SĐT nên mang email kỹ thuật kết thúc bằng `@patient.medischedule.local`, khi dữ liệu tài khoản được trả về cho màn Hồ sơ bệnh nhân hoặc màn Nhắc tái khám, thì trường `accountEmail` trả về rỗng (`null`) để giao diện không hiển thị địa chỉ email giả này.
- **AC-08 (Luồng chính — Lễ tân cấp lại mật khẩu tạm 6 ký tự tại quầy):** Với điều kiện người dùng đăng nhập có vai trò `RECEPTIONIST` hoặc `ADMIN` và hồ sơ bệnh nhân đang hoạt động đã liên kết với một tài khoản vai trò `PATIENT`, khi Lễ tân bấm **"Cấp lại MK"** và xác nhận, thì hệ thống sinh mật khẩu ngẫu nhiên mới gồm đúng 6 ký tự dễ đọc, cập nhật băm mật khẩu cho tài khoản đó, hiển thị hộp thoại thông tin đăng nhập một lần (SĐT + mật khẩu mới), và bệnh nhân đăng nhập được ngay bằng mật khẩu mới (mật khẩu cũ hết hiệu lực).
- **AC-09 (Trường hợp biên — Bảo vệ quyền và đối tượng khi cấp lại mật khẩu tạm):** Với điều kiện hồ sơ chưa liên kết tài khoản (`400 PATIENT_HAS_NO_ACCOUNT`), hồ sơ không tồn tại (`404 PATIENT_NOT_FOUND`), tài khoản liên kết không phải vai trò `PATIENT` (`409 ACCOUNT_NOT_PATIENT`), hoặc người gọi không có quyền `ADMIN`/`RECEPTIONIST` (`401`/`403`), khi gọi chức năng cấp lại mật khẩu tạm, thì hệ thống từ chối với mã lỗi tương ứng và không thay đổi mật khẩu.

## 4. Ảnh hưởng liên Capability (Flow C — Modify)

- **Capability đang sửa:** Quản lý hồ sơ & tài khoản bệnh nhân tại quầy lễ tân (`patient`, `auth`, `booking`).
- **Các capability có thể bị ảnh hưởng:**
  - `booking` (Check-in & Tiếp nhận vãng lai): gọi trực tiếp `PatientService.updateAtReception` khi lễ tân sửa nhanh thông tin hành chính lúc check-in / tiếp nhận vãng lai.
  - `emr` (Nhắc tái khám — `FollowUpReminderService`): đọc trực tiếp `users.email` qua `FollowUpQueryRepository` để hiển thị thông tin liên hệ của bệnh nhân tái khám.
  - `support` / `schedule`: đọc `AuthService.briefs(...)` để lấy tên người dùng.
- **Blast radius code-level (caller thật trong code):**
  - `PatientService.updateAtReception` (`PatientService.java:361`) — được gọi bởi:
    - `ReceptionAppointmentController.updatePatient` (`ReceptionAppointmentController.java:167`)
    - `AppointmentService.checkIn` (`AppointmentService.java:574`)
    - `AppointmentService.walkIn` (`AppointmentService.java:610`)
    - `PatientService.findOrCreateFromReception` (`PatientService.java:180`)
  - `PatientService.update` (`PatientService.java:244`) — được gọi bởi `AdminPatientController.update`.
  - `AuthService.updateContact` (`AuthService.java:244`) — hiện mới được gọi bởi `PatientService.updateMine`.
  - `FollowUpReminderService` (`FollowUpReminderService.java:152`) & `FollowUpPage.tsx` (`FollowUpPage.tsx:136`) — đọc và hiển thị `accountEmail`.
- **Đề xuất phạm vi kiểm thử hồi quy cho QA:**
  - Tạo mới tài khoản bằng SĐT, đăng nhập bằng SĐT + mật khẩu 6 ký tự.
  - Lễ tân sửa SĐT trên hồ sơ đã có tài khoản (cả SĐT trống mới lẫn SĐT trùng tài khoản khác).
  - Hồ sơ thứ 2 dùng chung SĐT với tài khoản đã có (`phoneUsedByOtherAccount`).
  - Cấp lại mật khẩu tạm 6 ký tự và kiểm tra mật khẩu cũ bị vô hiệu, mật khẩu mới đăng nhập thành công.
  - Kiểm tra API Nhắc tái khám / Hồ sơ bệnh nhân không trả về đuôi `@patient.medischedule.local`.

## 5. Giả định

- **GĐ-01:** Khi hồ sơ chưa có tài khoản nhưng SĐT của hồ sơ đã thuộc về một tài khoản khác (ví dụ mẹ và con nhỏ dùng chung SĐT), hệ thống **không tự gắn chung `ownerUserId`** (vì ràng buộc CSDL `uq_patient_owner` quy định mỗi tài khoản tối đa một hồ sơ bệnh nhân), mà hiển thị rõ nhãn **"SĐT đã gắn TK khác"** và khóa nút tạo tài khoản — áp dụng cho **US-02, AC-06**. Nếu muốn cho phép 1 tài khoản quản lý nhiều hồ sơ người thân thì phải mở một task kiến trúc riêng để bỏ `uq_patient_owner`.
- **GĐ-02:** Chức năng **"Cấp lại MK"** tại quầy chỉ được phép đặt lại mật khẩu cho tài khoản có vai trò `PATIENT` (chặn cứng nếu `ownerUserId` trỏ tới tài khoản nhân viên/quản trị) và không khóa phiên JWT cũ đang mở (do hệ thống dùng stateless JWT) — áp dụng cho **US-05, AC-08, AC-09**. Nếu cần thu hồi ngay các phiên JWT đang đăng nhập của bệnh nhân thì cần bổ sung cơ chế token version/blacklist ở module `auth`.

## 6. Kết quả triển khai & Kiểm thử QA

- **Báo cáo kiểm thử chi tiết:** [`docs/tests/reception-patient-account-hardening-test-cases.md`](../tests/reception-patient-account-hardening-test-cases.md) — **Verdict: PASSED**.
- **Unit tests:** `AuthServiceTest` (7/7), `PatientServiceTest` (24/24), `ReceptionDeskServiceTest` (20/20), `FollowUpReminderServiceTest` (16/16) → **67/67 PASS**.
- **Frontend typecheck:** `npm --prefix D:\medischedule\web run typecheck` → **PASS** (`exit code 0`).
- **Kiểm thử HTTP & DB thực tế:** Đạt toàn bộ `TC-01..TC-08` (`AC-01..AC-09`), đã dọn sạch dữ liệu test (`CLEANUP_REMAINING=0`).
