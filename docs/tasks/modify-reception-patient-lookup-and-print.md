# CHANGE SPEC (Flow C): Menu Hồ sơ bệnh nhân cho Lễ tân, In phiếu STT tiếp đón và Tự làm mới hàng đợi (`reception-patient-lookup-and-print`)

- **Trạng thái:** Đã phê duyệt (BA + TL Review inline — Quyết định A2)
- **Domain:** `patient`, `booking`, `admin/reception`, `admin/layout`

## 1. Mục tiêu & Delta thay đổi
Hoàn thiện bộ công cụ quầy lễ tân giúp tiếp nhận, tra cứu bệnh nhân và điều phối phòng khám nhanh chóng:
1. **Menu "Hồ sơ bệnh nhân" (`/admin/reception-patients`):**
   - Bổ sung API tìm kiếm phân trang (`GET /api/reception/patients/search`), tạo mới hồ sơ đầy đủ (`POST /api/reception/patients`), và xem lịch sử khám của bệnh nhân (`GET /api/reception/patients/{id}/appointments`).
   - Thêm trang `ReceptionPatientsPage.tsx` với bộ lọc tìm kiếm theo họ tên, SĐT, CCCD, mã bệnh nhân; nút tạo mới hồ sơ (`PatientFormFields`); nút sửa (`PatientQuickModal`); và modal lịch sử các lượt khám.
   - Gắn mục menu **"Hồ sơ bệnh nhân"** vào `AdminLayout.tsx` (hiển thị cho `RECEPTIONIST`, ẩn khỏi menu `ADMIN` để tránh trùng với mục quản trị bệnh nhân; khắc phục so khớp tiền tố URL `/admin/reception` vs `/admin/reception-patients`).
2. **In phiếu số thứ tự (STT) tiếp đón (`QueueTicketModal.tsx`):**
   - Hiển thị modal phiếu STT chuẩn in nhiệt/A5 gồm: tên phòng khám (từ `contentApi.homepage`), số thứ tự nổi bật, mã lịch hẹn, thông tin bệnh nhân, bác sĩ / chuyên khoa / phòng, ca khám / ngày khám / giờ check-in.
   - Hỗ trợ tự động mở phiếu ngay sau khi **Check-in** (`CheckInDialog`) hoặc **Tiếp đón tại quầy** (`WalkInDialog`), đồng thời bổ sung nút **In STT** ngay trên hàng đợi (`TodayCheckInTab`, `ClinicQueueTab`) kèm CSS `@media print` dùng `var(--ms-*)`.
3. **Tự động làm mới hàng đợi (Auto-refresh):**
   - `TodayCheckInTab` và `ClinicQueueTab` tự động polling mỗi `15_000 ms` (`refetchInterval: 15_000`, `refetchIntervalInBackground: false`).

## 2. Quy tắc nghiệp vụ (AC)
- **AC-01 (Tìm kiếm & Tạo hồ sơ bệnh nhân):** Tìm kiếm chỉ trả về hồ sơ chưa gộp (`merged_into_id IS NULL`), khớp gần đúng không phân biệt hoa thường trên `full_name`, `phone`, `national_id`, `patient_code`. Tạo mới qua `POST /api/reception/patients` kiểm tra hợp lệ `ReceptionPatientRequest` và trả `201 Created`.
- **AC-02 (Lịch sử khám theo bệnh nhân):** `GET /api/reception/patients/{id}/appointments` xác thực bệnh nhân tồn tại và chưa gộp (`requireActive`), trả `Page<AppointmentRow>` sắp xếp mới nhất trước. Role ngoài `ADMIN`/`RECEPTIONIST` bị từ chối `403`.
- **AC-03 (Phân quyền & điều hướng menu):** `RECEPTIONIST` thấy và truy cập được `/admin/reception-patients`; `ADMIN` không bị hiển thị menu trùng; active menu key phân biệt chính xác `/admin/reception` và `/admin/reception-patients`.
- **AC-04 (Phiếu STT & Polling):** `CheckInDialog` và `WalkInDialog` có thể mở `QueueTicketModal` sau khi thành công; `TodayCheckInTab` và `ClinicQueueTab` tự động làm mới danh sách khi tab đang mở (`15s`).

## 3. TL Review (inline — APPROVED)
- Không cần migration mới (tái sử dụng schema `patient`, `appointment` hiện có).
- `AppointmentService.listByPatient` gọi `PatientService.requireActive` qua service boundary, không gọi chéo repository.
- `AppointmentRepository` tái sử dụng `ROW_SELECT` + `ROW_FROM` và projection `AppointmentRowView`.
- CSS tuân thủ quy ước `--ms-*`, không mã màu cứng, không `box-shadow`.
