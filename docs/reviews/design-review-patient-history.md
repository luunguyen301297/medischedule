# TECH REVIEW REPORT: Khu bệnh nhân — Lịch hẹn của tôi, Lịch sử khám, Hồ sơ khám bệnh

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1
- **Phase kế:** `dev` (không cần contract-detail: 2 cột nullable + 6 endpoint đọc/hủy, field đã liệt kê trong design §3)

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt. AC-01…AC-38 đều có phần đáp ứng (§2.1–2.6); GĐ-01…GĐ-13 được theo đúng (D1 cho
  GĐ-01/02, §2.2 cho GĐ-03/04/05, §2.6 ẩn nút cho GĐ-06/07/09, §5 cho GĐ-11, D8 cho GĐ-12). Không có phần design ngoài
  spec; `cancelled_at` (D2) truy về AC-11. "Dạng bào chế" lấy từ `drug.unit` là ánh xạ dữ liệu có sẵn, không đổi nghiệp vụ.
- **Kiến trúc & Pattern:** Đạt. Chiều phụ thuộc `emr → booking/patient/pharmacy/storage`, `booking` không gọi `emr` —
  tránh vòng bean. Read-model native join chỉ-đọc theo đúng ngoại lệ đã ghi ở `AppointmentRepository`. Ownership tập trung
  ở `PatientService`. Hủy của lễ tân giữ nguyên hành vi.
- **Dữ liệu & API Contract:** Đạt, kèm lưu ý query (Action Item 1). Payload gọn: danh sách lịch giới hạn 24 tháng,
  lịch sử một hồ sơ.
- **Bảo mật & Phân quyền:** Đạt, kèm lưu ý file kết quả (Action Item 2). 404 thay 403 cho tài nguyên của tài khoản khác,
  userId lấy từ JWT, `from` chống open redirect.

## 2. Danh sách hành động (Action Items)

1. **Query danh sách lịch (`findMyRows`):** không viết `p.owner_user_id = :userId OR a.booked_by_user_id = :userId` trên
   bảng join (OR qua hai bảng làm Postgres quét cả `appointment`). Viết
   `a.patient_id IN (SELECT id FROM patient WHERE owner_user_id = :userId) OR a.booked_by_user_id = :userId` để dùng được
   `idx_appointment_patient` + `idx_appointment_booked_by` (BitmapOr). Áp tương tự cho kiểm phạm vi khi hủy nếu viết bằng SQL.
2. **Endpoint file kết quả:** web mở blob URL cùng origin với app, nên file `text/html`/`image/svg+xml` sẽ chạy script
   trong origin của app. Chỉ trả inline khi content-type thuộc `image/png`, `image/jpeg`, `image/webp`, `application/pdf`;
   loại khác trả `Content-Disposition: attachment` với `application/octet-stream`. Luôn thêm
   `X-Content-Type-Options: nosniff`. Web: chỉ `window.open(blobUrl)` cho 4 loại trên, còn lại tải xuống.
3. **Hạn hủy:** một hàm duy nhất trong `AppointmentService` tính `cancelDeadline` (dùng cho cả `myAppointments` và
   `cancelByPatient`) để UI và server không lệch. Test biên: đúng bằng deadline (cho hủy), quá 1 phút (chặn), lịch chưa
   xếp giờ (mốc = đầu buổi), `booking.cancel_before_hours` không có trong bảng cài đặt (mặc định 2).
4. **`cancelByPatient`:** thứ tự kiểm bắt buộc: khóa dòng → phạm vi (404) → trạng thái (409 `NOT_CANCELLABLE`) → hạn giờ
   (409 `CANCEL_TOO_LATE`). Phạm vi phải kiểm trước trạng thái, để tài khoản khác không phân biệt được lịch tồn tại qua mã 409.
5. **Migration dữ liệu mẫu V24:** chạy cả ở môi trường thật (nằm trong `db/migration`). Tài khoản mẫu chỉ role PATIENT,
   tạo theo đúng cách V9 tạo tài khoản mẫu, email miền không gửi được (vd. `@example.com`); không tạo tài khoản nhân viên.
   Ngày lịch BOOKED tính theo `CURRENT_DATE` lúc chạy migration — chấp nhận việc về sau chúng thành lịch quá khứ còn
   "Đã đặt"; ghi điều này trong comment đầu file.
6. **Test bắt buộc (backend):** service — `cancelByPatient` (4 nhánh ở mục 4 + hủy lịch `BOOKED_FOR`), `myAppointments`
   (không lẫn lịch tài khoản khác, `hasRecord` false với `BOOKED_FOR`), `EmrService.detail` (chưa ký → 404, hồ sơ người
   khác → 404, thuốc thay thế APPROVED/PENDING, `flag` HIGH/LOW/NORMAL/null), `createByPatient` ghi `bookedByUserId`;
   controller — `/api/patient/**` trả 403 với role RECEPTIONIST. Hồi quy: test hủy của lễ tân vẫn cho CHECKED_IN.
7. **Cập nhật `docs/modules.md`** khi xong: emr/pharmacy/patient có code mới, khu web `features/patient` (`/me/*`).
