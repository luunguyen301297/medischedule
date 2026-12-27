# KỊCH BẢN & KẾT QUẢ KIỂM THỬ QA: Lô 2 (`mobile-patient-booking-mvp`)

- **Ngày thực hiện:** 2026-12-27
- **Trạng thái:** **PASSED (`100%` — `17/17` AC đạt)**
- **Phân tích tĩnh (`flutter analyze`):** `No issues found!` (`0` lỗi, `0` cảnh báo, `0` info)
- **Unit & Widget Tests (`flutter test`):** `14/14` test cases **PASSED** (`test/auth_and_network_test.dart`, `test/widget_test.dart`, `test/booking_mvp_test.dart`)
- **Kiểm thử API / Phân quyền / DB thực tế (`http://localhost:8085`):** Đã kiểm chứng thực tế `200`, `201`, `204`, `400`, `401`, `403`, `409` và dọn sạch dữ liệu QA tạm trong PostgreSQL (`0|0|0` bản ghi còn sót).
- **Trình duyệt trực quan (`Google Chrome`):** Đã khởi chạy và mở tại `http://localhost:5175` (`HTTP 200`).

---

## 1. Bảng Đối chiếu Nghiệm thu Từng AC (`AC-01` → `AC-17`)

| Mã AC | Mô tả tiêu chí nghiệm thu | Phương pháp kiểm chứng | Kết quả |
|---|---|---|---|
| `AC-01` | Đăng ký tài khoản Bệnh nhân mới (`POST /api/auth/register`) & tự động thiết lập phiên `PATIENT` | Widget Test + Live API `:8085` (`201 Created`, `role = PATIENT`) | **PASS** |
| `AC-02` | Đăng ký trùng Email/SĐT (`409`) hoặc sai dữ liệu (`400`) hiển thị lỗi tiếng Việt theo trường và giữ dữ liệu form | Widget Test + Live API `:8085` (`dup = 409`, `invalid = 400`) | **PASS** |
| `AC-03` | Xem & lưu Hồ sơ cá nhân (`GET / PUT /api/patient/profiles/me`), xử lý `204`/hồ sơ mới, chuẩn giới tính `Nam`/`Nữ`/`Khác` và nhãn chờ xác nhận BHYT | Widget Test + Live API `:8085` (`BN000041`, `bhytRate = null`) | **PASS** |
| `AC-04` | Tra cứu Chuyên khoa & Đội ngũ Bác sĩ (`GET /api/public/doctors`), lọc theo khoa/từ khóa và mở Wizard đặt lịch chọn sẵn bác sĩ | Widget Test + Live API `:8085` (`11` bác sĩ hoạt động) | **PASS** |
| `AC-05` | Gửi Yêu cầu đặt đích danh bác sĩ chờ xếp ca (`POST /api/public/doctor-requests` & `POST /api/doctor-requests`) | Widget Test (`_DoctorRequestSheet`) | **PASS** |
| `AC-06` | Bước 1 Wizard Đặt lịch: dải 14 ngày + buổi khám + bác sĩ trực ca + hiển thị Phụ phí chỉ định theo khoa (`GET /api/public/designation-fees`) | Widget Test (`150.000 đ`) + Live API `:8085` (`3` ca, `10` bảng phí khoa) | **PASS** |
| `AC-07` | Bước 2 & 3 Đặt lịch cho Khách (`POST /api/public/bookings`) nhận Mã đặt lịch, giờ khám `+07:00` & Mã QR Phiếu hẹn | Widget Test + Live API `:8085` (`201 Created`, `44AU9S3Y`) | **PASS** |
| `AC-08` | Bước 2 & 3 Đặt lịch cho Bệnh nhân (bản thân & đặt hộ `other` qua `POST /api/bookings`) và tự làm mới danh sách lịch hẹn | Live API `:8085` (`self = KSWYTMTJ`, `family = UB93UMQN`) | **PASS** |
| `AC-09` | Xử lý lỗi đặt lịch `400` / `409` / `429` giữ nguyên dữ liệu biểu mẫu và hiển thị thông báo tiếng Việt từ Backend | Widget Test (`409 SHIFT_FULL` giữ nguyên tên/SĐT khách) | **PASS** |
| `AC-10` | Xem và lọc `Lịch hẹn của tôi` (`GET /api/patient/appointments`) theo `people`, tách `Sắp tới` / `Lịch sử`, hiển thị Phòng & `STT` | Widget Test (`STT 5`, `Phòng 201`) + Live API `:8085` (`people = 2, items = 2`) | **PASS** |
| `AC-11` | Tự hủy lịch hẹn trong hạn (`POST /api/patient/appointments/{id}/cancel`), xóa lịch nhắc và chặn hủy lặp lần 2 (`409`) | Widget Test + Live API `:8085` (`CANCELLED`, `recancel = 409`) | **PASS** |
| `AC-12` | Tự đổi lịch tối đa `2` lần (`POST .../reschedule`), khóa cặp `ngày + buổi` cũ, cảnh báo & khóa nút khi bác sĩ chỉ định cũ không trực | Widget Test (khóa nút `onPressed == null` tới khi chọn rõ) + Live API `:8085` (`count = 1`) | **PASS** |
| `AC-13` | Ẩn/khóa nút Hủy & Đổi khi hết hạn `cancelBeforeHours` hoặc đã hết `2/2` lượt đổi kèm dòng giải thích rõ | Widget Test (`MS-FAM-902` với `rescheduleCount = 2`) | **PASS** |
| `AC-14` | Hiển thị Mã QR Phiếu hẹn chuẩn ISO/IEC 18004 (`MsQrCodeView` từ `bookingCode`) + sao chép mã lịch | Widget Test (`QrPassSheet` & màn hình Đặt lịch thành công) | **PASS** |
| `AC-15` | Biểu tượng Chuông thông báo khu Bệnh nhân (`unread-count`) + danh sách & đánh dấu đã đọc (`POST /api/patient/notifications/read`) | Widget Test (`2` chưa đọc → `Đọc tất cả`) + Live API `:8085` | **PASS** |
| `AC-16` | Lập lịch Nhắc đến giờ hẹn (`24h` & `2h`) trên thiết bị + ghim thẻ nổi `"Hôm nay bạn có lịch khám"` đầu Tab 1 & Tab 2 | Widget Test (`TodayAppointmentBanner` & `appointmentReminderProvider`) | **PASS** |
| `AC-17` | Giao diện phẳng (`elevation = 0`), màu nhấn `#0E7490`, nút chạm `>= 48dp`, không tràn chữ ở `textScaler = 1.3` trên `360x800` | Widget Test (`tester.takeException() == null` xuyên suốt) | **PASS** |

---

## 2. Nhật ký Phát hiện & Khắc phục trong Cổng QA Thực tế

1. **Chuẩn hóa giá trị Giới tính với `@Pattern` của Backend (`SelfPatientRequest`):**
   - Khi chạy kiểm thử trực tiếp `PUT /api/patient/profiles/me` trên `:8085`, phát hiện Backend ràng buộc `@Pattern(regexp = "^(Nam|Nữ|Khác)?$")`.
   - Đã đồng bộ ngay `ProfileScreen` gửi chính xác `'Nam'`, `'Nữ'`, `'Khác'` và xác minh lại trực tiếp trên `:8085` nhận `200 OK` (`code = BN000041`).
2. **Dọn sạch dữ liệu kiểm thử trong PostgreSQL (`medischedule`):**
   - Đã xóa toàn bộ thông báo, lịch hẹn, hồ sơ bệnh nhân và tài khoản QA tạm; truy vấn đối chiếu xác nhận `users_left = 0`, `patients_left = 0`, `appts_left = 0`.
