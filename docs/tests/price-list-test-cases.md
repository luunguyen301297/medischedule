# Test cases: price-list (Cài đặt > Bảng giá)

Spec: `docs/tasks/price-list-ba-spec.md`. Chạy ngày 2026-11-30 trên DB tạm `qa_price_list` (backend :8097, web :5186), đã xoá sau khi chạy.

| AC | Tầng | Cách kiểm | Kết quả |
|---|---|---|---|
| AC-01 | UI | Menu Cài đặt có "Bảng giá", mở `/admin/prices` | Đạt |
| AC-02 | API | `GET /api/admin/services` không token → 401; controller `hasRole('ADMIN')` | Đạt |
| AC-03 | UI | Danh sách: tên, loại, khoa/"Dùng chung", giá VND, công tắc; lọc loại/khoa/tên | Đạt |
| AC-04 | API | Tạo LAB dùng chung "Siêu âm bụng" 200.000 | Đạt |
| AC-05 | API + unit | Giá âm → "Giá không được âm"; giá 1.5 → "Giá là số nguyên VND" | Đạt |
| AC-06 | API + UI | Phí chỉ định không khoa → `SPECIALTY_REQUIRED`; form báo lỗi tại ô Chuyên khoa | Đạt |
| AC-07 | API + UI + unit | Thêm phí thứ hai cho khoa → 409 `DESIGNATION_FEE_EXISTS`; race unique index → 409 (unit) | Đạt |
| AC-08 | API (DB thật) | " công THỨC máu " LAB khoa null → `SERVICE_NAME_EXISTS` (native query với khoa null chạy đúng) | Đạt |
| AC-09 | API + UI | Ngừng phí khoa 1, tạo phí mới; mở lại phí cũ → 409, thông báo trên UI | Đạt |
| AC-10 | Unit | Sửa giá khi khoa đã ngừng vẫn lưu; khoa ngừng không chọn được khi tạo | Đạt |
| AC-11 | Unit | `createByGuest` / `createByPatient` qua `assignSchedule` lấy phí theo khoa bác sĩ | Đạt |
| AC-12 | UI + DB | Lễ tân đặt hộ BS Nội tổng quát → `designation_fee = 80000` | Đạt |
| AC-13 | Unit | `reassignDoctor` → 0; check-in / vãng lai / yêu cầu bác sĩ giữ 0 | Đạt |
| AC-14 | Unit | Khoa chưa có / ngừng phí → 0 | Đạt |
| AC-15 | Thiết kế | Phí chỉ ghi lúc đặt/đổi lịch; đổi bảng giá không chạm `appointment` | Đạt |
| AC-16 | Unit | Đổi lịch sang bác sĩ khác → phí theo khoa mới (120.000); không bác sĩ → 0 | Đạt |
| AC-17 | UI | Trang chủ chọn BS khoa Nhi → "Phụ phí chỉ định bác sĩ: 100.000 đ"; đổi lịch dùng cùng hook | Đạt |
| AC-18 | Sẵn có | `AppointmentCard` hiện "Phụ phí chỉ định" khi > 0 | Không đổi |
| AC-19 | UI | Form lễ tân hiện "Phụ phí chỉ định: 80.000 đ" | Đạt |

Hồi quy: `AppointmentServiceTest`, `PatientAppointmentServiceTest`, `PatientRescheduleServiceTest`, `ReceptionDeskServiceTest`, `DoctorRequestServiceTest` xanh; `npm run typecheck` sạch.
