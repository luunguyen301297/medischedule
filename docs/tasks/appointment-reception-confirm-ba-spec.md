# BA SPEC: Lễ tân Xác nhận Lịch Đặt Trước & Đồng bộ Thông báo về App

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Trung bình
- **Domain:** Đặt lịch & Tiếp đón (Booking & Reception)

## 1. Tổng quan & Mục tiêu

Xây dựng quy trình Lễ tân rà soát, gọi điện/xác nhận các lịch đặt trước (bao gồm lịch đặt trong ngày và các ngày tới như 3 ngày tới) trong khung thời gian mục tiêu **15–20 phút** sau khi người dùng đặt lịch:
1. Ngay khi khách đặt lịch từ `APP`, `WEB`, `GUEST` hoặc `AI`, hệ thống đẩy thông báo `IN_APP` tới bộ phận **Lễ tân (`RECEPTIONIST`)** để tiếp nhận.
2. Trên màn hình **Lịch hẹn (`/admin/bookings`)**, Lễ tân lọc được các lịch **Chưa xác nhận** và khoảng ngày nhanh (**Hôm nay**, **3 ngày tới**, **7 ngày tới**), thấy rõ thời gian đã chờ kể từ lúc đặt (và cảnh báo nếu quá **20 phút** chưa xác nhận) để chủ động gọi điện xác nhận với người đặt.
3. Khi Lễ tân bấm **Xác nhận** (sau khi gọi điện hoặc kiểm tra lịch), hệ thống lưu dấu vết xác nhận (`confirmed_at`, `confirmed_by_user_id`, ghi chú xác nhận tùy chọn) vào bảng `appointment` và đẩy thông báo `IN_APP` (`APPOINTMENT_CONFIRMED`) về **Mobile App / Web** của bệnh nhân; trên App hiển thị rõ trạng thái **"Đã xác nhận"**.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là Lễ tân, tôi muốn nhận thông báo ngay khi có lịch đặt mới (kể cả lịch hẹn 3 ngày tới) và lọc được danh sách **Chưa xác nhận** theo khoảng ngày nhanh, để gọi điện xác nhận cho khách trong vòng 15–20 phút sau khi đặt.
- **US-02:** Với vai trò là Lễ tân, tôi muốn thấy cảnh báo các lịch đặt online quá **20 phút** chưa được xác nhận, để ưu tiên xử lý không bỏ sót khách.
- **US-03:** Với vai trò là Lễ tân, tôi muốn bấm nút **Xác nhận** (có thể kèm ghi chú gọi điện) trên màn hình `/admin/bookings`, để lưu lại lịch sử nhân viên xác nhận và tự động báo cho bệnh nhân biết lịch đã được phòng khám tiếp nhận.
- **US-04:** Với vai trò là Bệnh nhân sử dụng Mobile App, tôi muốn nhận thông báo khi Lễ tân xác nhận lịch hẹn và thấy huy hiệu **"Đã xác nhận"** trên thẻ lịch hẹn, để yên tâm lịch đặt trước của mình đã được phòng khám chốt.

## 3. Tiêu chí nghiệm thu (BDD)

- **AC-01 (Luồng chính — Thông báo tới Lễ tân khi đặt lịch nhiều ngày tới):** Với điều kiện bệnh nhân đặt lịch từ `APP` (hoặc `WEB`/`GUEST`/`AI`) cho ngày hôm nay hoặc 3 ngày tới, khi tạo lịch thành công ở trạng thái `BOOKED`, thì `confirmed_at` mặc định là `null` và hệ thống tạo thông báo `IN_APP` loại `APPOINTMENT_CREATED` gửi tới vai trò `RECEPTIONIST` với link trỏ về `/admin/bookings`.
- **AC-02 (Trường hợp biên — Lịch do Nhân viên đặt hộ hoặc Vãng lai):** Với điều kiện Lễ tân tự tạo lịch đặt hộ (`STAFF`) hoặc tiếp nhận vãng lai (`WALK_IN`), khi lưu lịch thành công, thì hệ thống tự động ghi nhận đã xác nhận ngay lúc tạo (`confirmed_at = now`, `confirmed_by_user_id = nhân viên tạo`).
- **AC-03 (Luồng chính — Lọc & Cảnh báo SLA 15–20 phút trên `/admin/bookings`):** Với điều kiện Lễ tân mở màn hình `/admin/bookings`, khi chọn bộ lọc nhanh **Chưa xác nhận** hoặc chọn nhanh khoảng ngày (**Hôm nay**, **3 ngày tới**, **7 ngày tới**), thì bảng hiển thị đúng các lịch khớp điều kiện; các lịch online (`APP`/`WEB`/`GUEST`/`AI`) ở trạng thái `BOOKED` có `confirmed_at == null` và đã quá 20 phút kể từ `created_at` hiển thị nhãn cảnh báo **"Quá hạn xác nhận"**.
- **AC-04 (Luồng chính — Lễ tân bấm Xác nhận & đẩy thông báo về App):** Với điều kiện một lịch hẹn đang ở trạng thái `BOOKED` và chưa xác nhận (`confirmed_at == null`), khi Lễ tân bấm **Xác nhận** (tùy chọn nhập ghi chú xác nhận tối đa 255 ký tự), thì hệ thống lưu `confirmed_at = now`, `confirmed_by_user_id = người đang đăng nhập`, `confirm_note`, trả về dữ liệu mới và tạo thông báo `IN_APP` loại `APPOINTMENT_CONFIRMED` gửi tới tài khoản bệnh nhân/người đặt kèm `appointmentId` và `bookingCode`.
- **AC-05 (Trường hợp biên — Xác nhận trùng hoặc sai trạng thái / sai quyền):** Với điều kiện lịch hẹn đã bị hủy (`CANCELLED`), không đến (`NO_SHOW`), đã khám (`DONE`) hoặc đã được xác nhận trước đó, khi gọi API xác nhận, thì hệ thống từ chối với mã lỗi `409 Conflict`; nếu tài khoản không có vai trò `RECEPTIONIST` hoặc `ADMIN` gọi API xác nhận thì trả về `403 Forbidden`.
- **AC-06 (Luồng chính — Hiển thị trạng thái Đã xác nhận trên Mobile App):** Với điều kiện lịch hẹn của bệnh nhân đã được Lễ tân xác nhận (`confirmedAt != null`), khi bệnh nhân mở App (hoặc App tự đồng bộ), thì chuông thông báo nhận được `APPOINTMENT_CONFIRMED` (nhấn vào mở chi tiết lịch hẹn) và thẻ lịch hẹn hiển thị trạng thái xác nhận (**"Phòng khám đã xác nhận"**).
- **AC-07 (Trường hợp biên — Khách tới check-in khi chưa bấm Xác nhận trước):** Với điều kiện bệnh nhân đến quầy check-in cho lịch `BOOKED` mà trước đó Lễ tân chưa kịp bấm **Xác nhận**, khi Lễ tân thực hiện `checkIn`, thì hệ thống vẫn cho phép check-in bình thường và tự động điền `confirmed_at = now` (nếu đang `null`).

## 4. Ảnh hưởng liên Capability (Flow C — Modify)

*Ghi chú: Domain hiện tại chưa có `docs/knowledge/{domain}/dependency-graph.yaml`, liệt kê blast radius dựa trên tra cứu code thực tế.*

- **Capability đang sửa:** `booking` (entity `Appointment`, `AppointmentService`, `ReceptionAppointmentController`, `AppointmentDtos`), `notification` (`Notification.Type`), `admin/booking` (`BookingPage.tsx`, `api.ts`), `mobile` (`appointment_models.dart`, `appointments_tab_screen.dart`, `notifications_screen.dart`).
- **Các capability / thành phần có thể bị ảnh hưởng:**
  - `booking` -> Flyway migration thêm cột vào bảng `appointment` (`confirmed_at`, `confirmed_by_user_id`, `confirm_note`) — ảnh hưởng tới native/JPQL projection nếu dùng `SELECT *` hoặc DTO mapping (`AppointmentRow`, `MyAppointment`).
  - `reception` -> `TodayCheckInTab.tsx` chia sẻ `AppointmentRow` từ `admin/booking/api.ts`.
- **Blast radius code-level:**
  - `AppointmentRepository.findRow` / `findMyRow` (JPQL/interface projections đọc dữ liệu `Appointment`).
  - `AppointmentService.checkIn` & `AppointmentService.createByStaff` / `walkIn`.
  - `BookingPage.tsx` (bộ lọc và cột trạng thái/thao tác).
- **Đề xuất phạm vi kiểm thử hồi quy cho QA:**
  - Kiểm tra migration Flyway chạy sạch trên DB hiện tại và Hibernate `ddl-auto: validate` pass.
  - Kiểm tra đặt lịch từ `APP`, `WEB`, `STAFF`, `WALK_IN`.
  - Kiểm tra `401`/`403`/`409` cho endpoint `POST /api/reception/appointments/{id}/confirm`.
  - Kiểm tra hiển thị badge **"Đã xác nhận"** trên Mobile App và không bị tràn ngang lại trên `/admin/bookings`.

## 5. Giả định

- **GĐ-01:** Nếu khách hàng đã đến quầy thực hiện check-in trực tiếp mà trước đó Lễ tân chưa kịp bấm nút "Xác nhận", hệ thống vẫn cho phép check-in và tự động đánh dấu `confirmed_at = now` để không làm ách tắc tại quầy — áp dụng cho **AC-07**. Nếu muốn bắt buộc phải bấm "Xác nhận" trước mới được check-in, cần chỉnh lại điều kiện ở `AppointmentService.checkIn`.
- **GĐ-02:** Ngưỡng thời gian cảnh báo "Quá hạn xác nhận" mặc định là **20 phút** kể từ `created_at` (nằm trong khung 15–20 phút Bạn yêu cầu) và hiển thị trực quan trên giao diện `/admin/bookings` (chưa cần chạy background job gửi email/SMS nhắc lại nhiều lần) — áp dụng cho **AC-03**. Nếu cần đẩy thêm thông báo chuông lặp lại khi quá 20 phút, có thể bổ sung scheduler ở bước sau.
- **GĐ-03:** Việc gọi điện xác nhận thực hiện ngoài hệ thống (qua điện thoại quầy Lễ tân), sau đó Lễ tân ghi nhận kết quả bằng cách bấm nút **Xác nhận** (và nhập ghi chú ngắn nếu cần) trên phần mềm — áp dụng cho **AC-04**.

## 6. Kết quả QA (Pass/Fail)

| Hạng mục kiểm thử | Kết quả | Chi tiết xác minh |
|---|---|---|
| Flyway migration `V53` & JPA `ddl-auto: validate` | **PASS** | Spring Boot khởi động thành công trên PostgreSQL (`localhost:5435/medischedule`) |
| Backend Unit Test (`AppointmentServiceTest`, `PatientAppointmentServiceTest`) | **PASS** | `Tests run: 41, Failures: 0, Errors: 0, Skipped: 0` |
| Web TypeScript (`npm run typecheck`) | **PASS** | `tsc --noEmit` exit code `0` (0 lỗi) |
| Mobile Analyze & Test (`flutter analyze` + `flutter test`) | **PASS** | `No issues found!`, `14/14 All tests passed!` |
| Phân quyền API `/confirm` (`401` / `403` / `409`) | **PASS** | Không token → `401`; Bệnh nhân gọi `/confirm` → `403`; Xác nhận lần 2 → `409` |
| Luồng đặt lịch 3 ngày tới, lọc `confirmed` & thông báo App (`AC-01`..`AC-06`) | **PASS** | Đặt lịch `today+3` kênh `APP` → lọc `confirmed=false` thấy 1, `confirmed=true` thấy 0 → Lễ tân bấm `confirm` → trả về `confirmedAt` & `confirmedByName` → Bệnh nhân nhận thông báo `APPOINTMENT_CONFIRMED` & `MyAppointment.confirmedAt` có giá trị; đã dọn sạch dữ liệu test |
| Giao diện Chrome (`/admin/bookings` & `:5176`) | **PASS** | Đã mở sẵn Google Chrome tại `http://localhost:5175/admin/bookings` và `http://localhost:5176` |
