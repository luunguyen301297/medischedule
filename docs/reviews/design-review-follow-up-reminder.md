# TECH REVIEW REPORT: Nhắc tái khám

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt. 28/28 AC có chỗ đáp ứng (bảng truy vết mục 7 design); GĐ-01..08 được theo đúng. Phần
  không truy về AC: cột `created_by_user_id` (audit, rẻ, không hiện UI — giữ). AC-25 "chọn sẵn hồ sơ" được hiện thực bằng
  đặt-cho-mình / đặt-cho-người-khác vì widget không có khái niệm hồ sơ — đúng ý nghiệp vụ, chấp nhận.
- **Kiến trúc & Pattern:** Đạt. `/api/reception/*` + `hasAnyRole` đúng tiền lệ; read-model native query chỉ đọc đúng ngoại
  lệ đã có ở `AppointmentRepository`; ghi notification đi qua `NotificationService`.
- **Dữ liệu & API Contract:** Đạt, không cần phase `contract` (2 migration nhỏ, 5 endpoint CRUD-đọc đơn giản). Index
  partial `follow_up_date` + `idx_notification_ref` đủ cho quy mô phòng khám.
- **Bảo mật & Phân quyền:** Đạt. Inbox lọc `user_id = me` ở mọi truy vấn; `read` lờ id lạ; PII không lên URL.

## 2. Danh sách hành động (Action Items)

1. **Một nguồn điều kiện đủ.** CTE điều kiện (bệnh án ký gần nhất, chưa đặt lịch sau, chưa gộp) viết **một lần** dạng
   hằng chuỗi như `ROW_FROM`/`ROW_FILTER`, dùng chung cho list, count, summary và remind. Không chép tay 4 bản.
2. **Tham số canh, không NULL.** Theo ghi chú `AppointmentRepository`: tham số rỗng dùng `''`/`0` để Postgres suy kiểu;
   danh sách `recordIds` rỗng không được rơi vào `IN ()` — tách nhánh native query hoặc truyền `ARRAY[]::bigint[]` +
   `= ANY(:ids)`.
3. **Validate `RemindRequest` ở service**: đúng một trong `recordIds`/`filter`; `recordIds` 1..200; vượt 1000 dòng ở chế
   độ tất cả → 400 `TOO_MANY`; `from > to` / > 366 ngày → 400 `INVALID_RANGE`. Không để lọt 500.
4. **Migration:** `git fetch` và lấy số kế tiếp `origin/main` ngay trước commit (task `patient-medical-profile` chạy song
   song). Mở rộng cột `channel` trước khi thay CHECK. Mock data idempotent (`WHERE NOT EXISTS`), ngày tương đối
   `CURRENT_DATE`.
5. **`payload` JSONB** map như `MedicalRecord.vitalSigns` (`@JdbcTypeCode(SqlTypes.JSON) String`), serialize bằng
   `ObjectMapper` của Spring; không thêm thư viện.
6. **Test bắt buộc** (integration trên DB `qa_*`): AC-08 (bệnh án cũ có hẹn nhưng mới nhất không hẹn → không ra), AC-09
   (đặt lịch sau → ẩn; lịch đã huỷ → vẫn ra), AC-10 (chưa ký/đã gộp), AC-19 (bệnh án mới reset trạng thái nhắc), AC-20
   (id mất điều kiện → skipped), AC-26 (bệnh nhân B không đọc/đánh dấu được thông báo của A), AC-03 (DOCTOR 403).
7. **Prefill đặt lịch:** xoá `location.state` sau khi dùng (`replace`); đặt lịch không prefill phải giữ hành vi cũ
   (hồi quy). Ngày "hôm nay" ở web tính theo giờ phòng khám bằng helper sẵn có, không `new Date()` trần.
8. **NO_SHOW** (rủi ro design mục 6): giữ đúng spec AC-09, không tự đổi.
