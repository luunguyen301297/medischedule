# BA SPEC: Đồng bộ Check-in, Kênh đặt lịch App và Tối ưu Chiều ngang Màn hình Lễ tân

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Trung bình
- **Domain:** Đặt lịch & Tiếp đón (Booking & Reception)

## 1. Tổng quan & Mục tiêu

Xử lý 3 vấn đề thực tế khi vận hành đồng thời Mobile App bệnh nhân và Web Lễ tân:
1. Khi Lễ tân xác nhận check-in cho bệnh nhân, hệ thống cần phát thông báo in-app tới tài khoản bệnh nhân / người đặt và App cần tự động cập nhật trạng thái lịch hẹn (`BOOKED` -> `CHECKED_IN`, kèm STT khám) mà không bắt người dùng phải thoát ra vào lại hay kéo làm mới thủ công.
2. Khi bệnh nhân đặt lịch từ Mobile App, lịch hẹn phải được ghi nhận đúng kênh đăng ký là `APP` (thay vì bị gán cứng `WEB`) để Lễ tân nhận diện chính xác nguồn đặt lịch.
3. Tối ưu bố cục chiều ngang bảng dữ liệu ở màn hình Lễ tân (khung **Tiếp đón hôm nay** và trang **Hồ sơ bệnh nhân**) để hiển thị gọn gàng trên màn hình desktop/laptop chuẩn (từ `1280px` trở lên) mà không phải kéo thanh cuộn ngang mới xem được thông tin hoặc thao tác.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là Bệnh nhân sử dụng Mobile App, tôi muốn nhận được thông báo ngay trong App và thấy trạng thái lịch hẹn tự động chuyển sang "Đã check-in" kèm số thứ tự (STT) sau khi Lễ tân tiếp nhận, để tôi theo dõi được tiến trình chờ khám mà không cần thao tác tải lại thủ công.
- **US-02:** Với vai trò là Lễ tân, tôi muốn thấy chính xác kênh đặt lịch là `App` đối với các lịch được tạo từ Mobile App, để phân biệt đúng nguồn đặt lịch giữa App, Web và Đặt hộ/Vãng lai.
- **US-03:** Với vai trò là Lễ tân, tôi muốn bảng danh sách ở khung Tiếp đón hôm nay và trang Hồ sơ bệnh nhân hiển thị vừa vặn theo chiều ngang màn hình làm việc, để xem đủ thông tin và bấm nút thao tác nhanh mà không bị cuộn ngang bất tiện.

## 3. Tiêu chí nghiệm thu (BDD)

- **AC-01 (Luồng chính — Thông báo khi Lễ tân check-in):** Với điều kiện lịch hẹn đang ở trạng thái `BOOKED` và được gắn với tài khoản bệnh nhân hoặc người đặt hộ (`bookedByUserId`), khi Lễ tân thực hiện check-in thành công, thì hệ thống tạo thông báo `IN_APP` loại `PATIENT_CHECKED_IN` cho các tài khoản liên quan với nội dung chứa mã lịch, STT khám, tên bác sĩ/phòng (nếu có) và `payload` chứa `appointmentId`, `bookingCode`.
- **AC-02 (Trường hợp biên — Check-in lịch khách vãng lai/đặt hộ không có tài khoản):** Với điều kiện lịch hẹn là khách đặt không gắn tài khoản (`patient.userId == null` và `bookedByUserId == null`), khi Lễ tân thực hiện check-in, thì hệ thống vẫn hoàn tất check-in bình thường và không phát sinh lỗi khi gửi thông báo.
- **AC-03 (Luồng chính — App tự động cập nhật trạng thái & chuông thông báo):** Với điều kiện người dùng đang đăng nhập trên Mobile App và mở màn hình Lịch hẹn hoặc đang ở trong App, khi Lễ tân vừa check-in lịch hẹn của tài khoản đó, thì danh sách lịch hẹn và số lượng thông báo chưa đọc trên App tự động cập nhật sang `CHECKED_IN` (kèm STT) trong vòng tối đa 15 giây (hoặc ngay khi chuyển tab / quay lại màn hình) và nhấn vào thông báo sẽ mở chi tiết lịch hẹn tương ứng.
- **AC-04 (Luồng chính — Ghi nhận kênh `APP` khi đặt lịch từ Mobile):** Với điều kiện bệnh nhân đang dùng Mobile App (từ Wizard đặt lịch hoặc Trợ lý AI), khi hoàn tất đặt lịch, thì bản ghi lịch hẹn lưu trong DB có `channel = APP` và hiển thị nhãn `App` (hoặc `App mobile`) trên giao diện Lễ tân.
- **AC-05 (Trường hợp biên — Đặt lịch từ Web vẫn giữ kênh `WEB`):** Với điều kiện người dùng đặt lịch từ giao diện Web (không truyền chỉ báo kênh `APP`), khi tạo lịch hẹn thành công, thì hệ thống vẫn ghi nhận `channel = WEB` như hiện tại.
- **AC-06 (Luồng chính — Bố cục chiều ngang khung Tiếp đón hôm nay):** Với điều kiện Lễ tân mở tab **Tiếp đón hôm nay** trên màn hình có độ rộng chuẩn từ `1280px` trở lên, khi bảng hiển thị danh sách lịch hẹn (bao gồm các trạng thái và nút thao tác dài như `Check-in`, `Đổi lịch`, `Không đến`, `Hủy`), thì toàn bộ các cột hiển thị vừa khung bảng, không xuất hiện thanh cuộn ngang ở trạng thái mặc định và vẫn giữ đầy đủ thông tin, nút thao tác.
- **AC-07 (Luồng chính — Bố cục chiều ngang trang Hồ sơ bệnh nhân):** Với điều kiện Lễ tân mở trang **Hồ sơ bệnh nhân** trên màn hình có độ rộng chuẩn từ `1280px` trở lên, khi bảng hiển thị danh sách bệnh nhân (Mã BN, Họ tên/giới tính/ngày sinh, SĐT/CCCD, BHYT, Dị ứng, Tài khoản, Thao tác), thì bảng hiển thị gọn gàng trong khung nhìn mà không phải kéo thanh cuộn ngang mới thấy cột Thao tác; các thông tin phụ có thể gộp dòng hợp lý hoặc xuống dòng sạch sẽ.

## 4. Ảnh hưởng liên Capability (Flow C — Modify)

*Ghi chú: Domain hiện tại chưa có `docs/knowledge/{domain}/dependency-graph.yaml`, liệt kê blast radius dựa trên tra cứu code thực tế.*

- **Capability đang sửa:** `booking` (check-in, tạo lịch bệnh nhân), `notification` (phát thông báo in-app cho bệnh nhân), `reception` (Web Tiếp đón & Hồ sơ bệnh nhân), `mobile` (đặt lịch, đồng bộ lịch hẹn & thông báo).
- **Các capability / thành phần có thể bị ảnh hưởng:**
  - `booking` -> `PatientAppointmentController` & `AppointmentService.createByPatient` / `checkIn`: Thay đổi tham số nhận diện kênh và bổ sung gửi thông báo khi check-in.
  - `reception` -> `TodayCheckInTab.tsx`, `ReceptionPatientsPage.tsx`, `reception.css`: Thay đổi độ rộng/cách gộp cột bảng trên Web Lễ tân.
  - `mobile` -> `DioBookingRepository`, `myAppointmentsProvider`, `notificationsProvider`: Gửi kênh `APP` khi đặt lịch và thêm cơ chế tự làm mới trạng thái/thông báo.
- **Blast radius code-level:**
  - `AppointmentService.createByPatient(Long userId, PatientBookingRequest req)` — caller: `PatientAppointmentController.create`, unit/integration tests gọi `createByPatient`.
  - `AppointmentService.checkIn(Long id, CheckInRequest req)` — caller: `ReceptionAppointmentController.checkIn`.
  - `DioBookingRepository.createPatientBooking(...)` — caller: `BookingWizardScreen`, `AiChatScreen` (nếu có đặt từ AI).
- **Đề xuất phạm vi kiểm thử hồi quy cho QA:**
  - Kiểm tra đặt lịch từ Web vẫn ra kênh `WEB`, đặt từ App ra kênh `APP`.
  - Kiểm tra check-in lịch có tài khoản (tự đặt & đặt hộ) tạo đúng notification `PATIENT_CHECKED_IN` và không ảnh hưởng lịch walk-in/khách không có tài khoản.
  - Kiểm tra giao diện `TodayCheckInTab` và `ReceptionPatientsPage` ở viewport `1280x800` và `1440x900`.

## 5. Giả định

- **GĐ-01:** Vì hệ thống đã có sẵn `Appointment.Channel.APP` và `Notification.Type.PATIENT_CHECKED_IN` trong enum, ta tái sử dụng trực tiếp hai giá trị này thay vì thêm enum mới hay sửa schema DB — áp dụng cho **AC-01, AC-04**. Nếu cần phân biệt thêm kênh đặt qua AI trên App (`APP` vs `AI`), có thể bổ sung sau.
- **GĐ-02:** Cơ chế tự động cập nhật trên Mobile App sử dụng polling nhẹ định kỳ mỗi 10–15 giây khi App ở foreground (kết hợp refresh khi chuyển vào tab Lịch hẹn / mở chuông thông báo) để tránh phải mở thêm luồng SSE riêng cho lịch hẹn bệnh nhân — áp dụng cho **AC-03**. Nếu muốn realtime tức thì dưới 1 giây ở giai đoạn sau, có thể nâng cấp sang SSE/FCM Push.
- **GĐ-03:** Trên trang Hồ sơ bệnh nhân (`ReceptionPatientsPage`), để vừa khung ngang `1280px` mà không mất thông tin, các thông tin liên quan như SĐT & CCCD (hoặc BHYT & Dị ứng) có thể hiển thị gộp 2 dòng trong cùng cột và nút thao tác cho phép wrap gọn 2 hàng khi cần — áp dụng cho **AC-07**.

## 6. Kết quả QA (Pass/Fail)

| Hạng mục kiểm thử | Kết quả | Chi tiết xác minh |
|---|---|---|
| Backend Unit Test (`AppointmentServiceTest`, `PatientAppointmentServiceTest`) | **PASS** | `Tests run: 41, Failures: 0, Errors: 0, Skipped: 0` |
| Web TypeScript (`npm run typecheck`) | **PASS** | `tsc --noEmit` exit code `0` (0 lỗi) |
| Mobile Analyze & Widget/Unit Test (`flutter analyze` + `flutter test`) | **PASS** | `No issues found!`, `14/14 All tests passed!` |
| Phân quyền API (`401` / `403`) | **PASS** | Không token `/api/reception/appointments` -> `401`; Bệnh nhân gọi `check-in` -> `403` |
| Kênh đặt lịch `APP` vs `WEB` (`AC-04`, `AC-05`) | **PASS** | Đặt với `channel: "APP"` -> `channel = APP`; mặc định -> `channel = WEB` |
| Check-in phát thông báo & cập nhật trạng thái (`AC-01`, `AC-03`) | **PASS** | `check-in` -> `status = CHECKED_IN`, `STT = 1`, `unread-count` tăng `0 -> 1`, tìm thấy `PATIENT_CHECKED_IN` khớp `payload.appointmentId` & `bookingCode`; đã dọn sạch dữ liệu test trong DB |
| Giao diện Chrome Web Lễ tân (`:5175`) & Mobile (`:5176`) (`AC-06`, `AC-07`) | **PASS** | Đã bỏ `scroll={{ x: 'max-content' }}`, gộp cột `SĐT & CCCD` và `BHYT & Dị ứng` trên Hồ sơ bệnh nhân, co gọn cột & nút trên Tiếp đón hôm nay; đã mở cả `:5175/admin/reception` và `:5176` trên Chrome |
