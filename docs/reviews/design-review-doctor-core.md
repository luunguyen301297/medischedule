# TECH REVIEW REPORT: Khu Bác sĩ — Lô 1 (D3, D1, D2, D5)

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — Toàn bộ 27 AC (AC-01..AC-27) và 7 giả định (`GĐ-01`..`GĐ-07`) trong `docs/tasks/doctor-core-ba-spec.md` đều có phương án thiết kế tương ứng; không có phần dư ngoài phạm vi Lô 1.
- **Kiến trúc & Pattern:** Đạt — Giữ đúng ranh giới modular monolith, giao tiếp giữa các module qua service theo đồ thị một chiều không vòng lặp (`emr → pharmacy → booking → clinic/patient/schedule → system`). Tái sử dụng `StorageService`, `AuditLog`, `CarePlan`, `PriceListService`, `WorkScheduleService` và mô hình SSE tương đồng `SupportEventHub`.
- **Dữ liệu & API Contract:** Đạt — Schema mở rộng gọn trên các bảng sẵn có (`V40__doctor_core.sql`), có xử lý nới `NOT NULL` cho `medical_record` khi lưu nháp và partial unique index chống gọi 2 ca đồng thời. Cần tách rõ endpoint nhập kết quả text/chỉ số và upload file cho `LabOrder` (xem Action Items).
- **Bảo mật & Phân quyền:** Đạt — Tách riêng `/api/doctor/**` với `@PreAuthorize("hasAnyRole('DOCTOR','ADMIN')")` và kiểm tra quyền bác sĩ phụ trách ở service; `/api/public/queue-display/**` chỉ trả dữ liệu bảng gọi số công khai; file kết quả CLS lưu ở `private/lab/`.

## 2. Danh sách hành động (Action Items)

1. **Tách API kết quả cận lâm sàng (`D1`):** Thay vì gộp JSON và multipart trên cùng `PUT /api/doctor/lab-orders/{id}/result`, tách thành `PUT /api/doctor/lab-orders/{id}/result` (JSON: `resultText`, `resultValues`) và `POST /api/doctor/lab-orders/{id}/file` (`multipart/form-data`, PNG/JPG/WEBP/PDF tối đa 10 MB) để tránh lỗi bind Spring MVC và dễ kiểm thử.
2. **Bảo vệ ranh giới module (`pharmacy` ↔ `booking` ↔ `emr`):** Đảm bảo `PrescriptionService` chỉ gọi `AppointmentService` / `PatientService` / `ClinicCatalogService`, tuyệt đối không gọi `EmrService`/`DoctorEmrService`, và `AppointmentService` không gọi `EmrService`/`PrescriptionService`.
3. **Đồng thời & Chuyển phòng (`D3`):** `transferDoctor` phải khóa dòng cả `Appointment` lẫn `Shift` đích (`PESSIMISTIC_WRITE`), hỗ trợ tùy chọn `startTime` (nếu null với lịch không phải `WALK_IN` thì chọn ô giờ trống sớm nhất còn khả dụng trong ca đích, hết giờ thì trả `409 SHIFT_FULL`), đưa về `CHECKED_IN`, xóa `startedAt`, reset `callCount = 0` và ghi `AuditLog` `APPOINTMENT_TRANSFER`.
4. **Dược sĩ vs Bác sĩ trên API thuốc (`D2`):** Không mở quyền `DOCTOR` vào `/api/pharmacy/**`; dùng endpoint riêng `GET /api/doctor/drugs` gọi `PharmacyService.listDrugs(q, true)`.
5. **Kiểm thử vùng RỦI RO CAO (`booking`, `emr`, `pharmacy`, `patient`, `storage`, `db/migration`):** Dev phải viết unit test cho logic nghiệp vụ (giới hạn 1 `IN_PROGRESS`, chặn `NO_SHOW` < 3 lần gọi, kiểm tra dị ứng/trùng hoạt chất không dấu tiếng Việt, chặn ký bệnh án khi còn đơn nháp) và đảm bảo `compile` + `typecheck` sạch trước khi sang `code-review`.
