# TECHNICAL DESIGN: Phân hệ Nhân viên Xét nghiệm (`LAB_TECH`)

- **Target Component/Layer:** Fullstack (Flyway `V43__lab_technician.sql` + Backend `auth`/`emr` + Frontend `web/src/features/admin/lab`, `web/src/features/auth`, `web/src/features/doctor`).

## 1. Database Schema Changes (`V43__lab_technician.sql`)

1. Thêm vai trò `LAB_TECH` (`Kỹ thuật viên xét nghiệm`) vào bảng `roles` (`ON CONFLICT (code) DO NOTHING`).
2. Seed tài khoản demo `xetnghiem` (`xetnghiem.demo@medischedule.local`, mật khẩu `demo@123`, role `LAB_TECH`) trong `R__seed_dev_data.sql`.
3. Mở rộng `lab_order`:
   - Mở rộng `CHECK` của `status`: `CHECK (status IN ('ORDERED', 'IN_PROGRESS', 'DONE', 'CANCELLED'))`.
   - Thêm `received_at TIMESTAMPTZ`, `performed_by BIGINT REFERENCES users (id)`.

## 2. Backend API (`/api/lab/**`, `@PreAuthorize("hasAnyRole('LAB_TECH', 'ADMIN')")`)

- `GET /api/lab/orders?date=&status=&q=`: danh sách phiếu chỉ định xét nghiệm kèm thông tin bệnh nhân, bác sĩ chỉ định, mã lịch, dịch vụ và kết quả.
- `POST /api/lab/orders/{id}/receive`: chuyển `ORDERED` → `IN_PROGRESS` (ghi `receivedAt`, `performedBy`).
- `PUT /api/lab/orders/{id}/result`: nhập `resultText` & `values` → chuyển `DONE` (ghi `resultAt`, `performedBy`).
- `POST /api/lab/orders/{id}/file` & `GET /api/lab/orders/{id}/file`: tải lên & xem tệp kết quả (ảnh/PDF riêng tư trên MinIO).
- Bên Bác sĩ (`LabOrdersPanel.tsx`): bật `refetchInterval: 10_000` khi đang ở lượt khám `IN_PROGRESS` có phiếu `ORDERED`/`IN_PROGRESS` để kết quả từ Nhân viên XN tự động hiện về cho Bác sĩ xem ngay.
