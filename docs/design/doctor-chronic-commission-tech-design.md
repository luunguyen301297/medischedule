# TECHNICAL DESIGN: Khu Bác sĩ — Lô 3 (`D6`, `D7`)

- **Target Component/Layer:** Fullstack (Backend Spring Boot 3 + Flyway `V42__doctor_chronic_and_commission.sql` + Frontend React 18 / Ant Design 5 trên `web/src/features/doctor`).
- **BA Spec:** [`docs/tasks/doctor-chronic-commission-ba-spec.md`](../tasks/doctor-chronic-commission-ba-spec.md) (`Status: Approved`).

## 1. Database Schema Changes (`V42__doctor_chronic_and_commission.sql`)

1. **`health_measurement` (bổ sung xử lý cảnh báo `D6`):**
   - `alert_action VARCHAR(24) CHECK (alert_action IN ('CONTACTED', 'FOLLOW_UP_BOOKED'))`
   - `alert_note VARCHAR(500)`
   - `alert_handled_by BIGINT REFERENCES staff (id)`
2. **`commission_policy` (seed mặc định `GĐ-01`):**
   - Chèn 1 bản ghi mặc định (`effective_from = '2026-01-01'`, `per_visit_amount = 50000`, `consult_percent = 10.00`, `designation_bonus = 30000`) với `ON CONFLICT (effective_from) DO NOTHING`.

## 2. Kiến trúc Module & API Contract

- **Module `aftercare` (`DoctorChronicService`, `DoctorChronicController` — `/api/doctor/chronic/**`):**
  - `GET /api/doctor/chronic/plans?status=ACTIVE`: danh sách `CarePlan` của `requireDoctorStaff(me.id())`, kèm thông tin bệnh nhân (từ `PatientService`), số cảnh báo chưa xử lý (`alert_level IS NOT NULL AND alert_handled_at IS NULL`), sắp xếp ưu tiên có cảnh báo lên đầu.
  - `GET /api/doctor/chronic/plans/{planId}?metric=`: chi tiết `CarePlan` + danh sách `HealthMeasurement` theo thời gian.
  - `POST /api/doctor/chronic/plans/{planId}/measurements`: bác sĩ ghi nhận chỉ số đo mới; tự động so sánh với `thresholds` của `CarePlan` để gán `alertLevel` (`CRITICAL` / `WARNING` / `null`).
  - `POST /api/doctor/chronic/measurements/{measurementId}/handle`: xử lý cảnh báo (`alertAction`, `alertNote`), kiểm tra quyền sở hữu `CarePlan.doctorId == myStaffId`.
  - `PUT /api/doctor/chronic/plans/{planId}`: cập nhật `thresholds`, `reminderTimes`, `status` (`ACTIVE` / `ENDED`).
- **Module `commission` (`DoctorIncomeService`, `DoctorIncomeController` — `/api/doctor/income/**`):**
  - Định nghĩa `DoctorVisitIncomeProvider` trong `commission`, được `AppointmentService` (module `booking`) implement để trả danh sách lượt khám `DONE` của `doctorStaffId` trong tháng `[firstDay, lastDay]` (kèm `designationFee`, `bookingCode`, `patientName`, `visitDate`, `designated`).
  - `GET /api/doctor/income?month=YYYY-MM`:
    - Tìm `DoctorCommission` theo `(myStaffId, monthFirstDay)`. Nếu đã `LOCKED`, giữ nguyên số liệu đã chốt; nếu chưa có hoặc `DRAFT`, tính toán động từ `DoctorVisitIncomeProvider` + `CommissionPolicy` hiệu lực mới nhất `effective_from <= monthEnd`.
    - Trả về: `month`, `status`, `policy`, `visitCount`, `designatedCount`, `totalAmount`, `disputeStatus`, `disputeNote`, và `items` (chi tiết từng lượt khám).
  - `POST /api/doctor/income/dispute`: nhận `{ month, note }`; kiểm tra `disputeStatus != OPEN`, tạo mới hoặc cập nhật `DoctorCommission` với `disputeStatus = OPEN`, `disputeNote = note`.

## 3. Giao diện Frontend (`web/src/features/doctor`)

- Thêm 2 mục menu vào `DoctorLayout.tsx` & `DoctorRoutes.tsx`:
  - **"Bệnh nhân mạn tính"** (`/doctor/chronic` — `ChronicPage.tsx`): bảng danh sách bệnh nhân đang theo dõi (badge số cảnh báo chưa xử lý), drawer/panel chi tiết vẽ biểu đồ cột/đường SVG nội bộ theo `var(--ms-*)`, nút ghi nhận chỉ số mới, nút xử lý cảnh báo (`CONTACTED` / `FOLLOW_UP_BOOKED`), và modal chỉnh sửa ngưỡng/lịch nhắc.
  - **"Thu nhập & Hoa hồng"** (`/doctor/income` — `IncomePage.tsx`): chọn tháng (`DatePicker picker="month"`), thẻ tổng quan (`Số lượt khám`, `Lượt chỉ định`, `Tổng thu nhập dự kiến/đã chốt`, `Chính sách áp dụng`), bảng chi tiết từng lượt khám, nút **Gửi yêu cầu đối soát** (khi chưa `OPEN`), nút **Xuất CSV** và **In bảng kê** (`@media print`).
