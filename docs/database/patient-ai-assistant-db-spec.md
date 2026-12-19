# DATABASE ARCHITECTURE CHANGES: Trợ lý AI và nhắc chăm sóc Bệnh nhân

**Căn cứ:** `docs/tasks/patient-ai-assistant-ba-spec.md`, đã duyệt; `docs/design/patient-ai-assistant-tech-design.md`, đã duyệt nội bộ TL.

## 1. Chi tiết các bảng

### `notification` (mở rộng)

- Thêm `dedupe_key VARCHAR(180) NULL`.
- `NULL` cho mọi thông báo hiện tại và thông báo do nhân viên gửi thủ công; key có giá trị chỉ dành cho notification tự động cần idempotency.
- Bổ sung `'MEDICATION_REMINDER'` vào check constraint `ck_notification_type`; giữ nguyên mọi giá trị hiện tại gồm `FOLLOW_UP`, các `APPOINTMENT_*`, `DOCTOR_REQUEST_*`, `QUEUE_REORDERED`.
- Thêm unique partial index `uq_notification_dedupe_key` trên `dedupe_key WHERE dedupe_key IS NOT NULL`. Insert tự động dùng `ON CONFLICT (dedupe_key) WHERE dedupe_key IS NOT NULL DO NOTHING`.

### `medication_reminder`

Một hàng cấu hình cho một giờ nhắc của một item thuốc trong đơn:

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| `id` | `BIGINT GENERATED ALWAYS AS IDENTITY` | PK |
| `prescription_item_id` | `BIGINT` | NOT NULL, FK `prescription_item(id)` |
| `reminder_time` | `TIME` | NOT NULL, giờ địa phương `Asia/Ho_Chi_Minh` |
| `enabled` | `BOOLEAN` | NOT NULL DEFAULT TRUE |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT `now()` |
| `updated_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT `now()`; cập nhật từ service khi thay đổi cấu hình |

- Unique `uq_medication_reminder_item_time(prescription_item_id, reminder_time)`.
- Index `idx_medication_reminder_due(enabled, reminder_time)` cho tìm lịch nhắc đến hạn.
- Không lưu `patient_id`; ownership suy ra bằng join tới item → prescription → appointment → patient và so `patient.owner_user_id` với JWT. Tránh dữ liệu owner lặp gây lệch.
- Chỉ mở cấu hình khi prescription `DISPENSED`; ngày bắt đầu lấy từ `dispensed_at` theo giờ clinic; ngày cuối = ngày cấp phát + `prescription_item.days - 1`. Không phân tích `dosage` dạng text.

### `medication_reminder_occurrence`

Một occurrence cho mỗi lần lịch tới hạn:

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| `id` | `BIGINT GENERATED ALWAYS AS IDENTITY` | PK |
| `medication_reminder_id` | `BIGINT` | NOT NULL, FK `medication_reminder(id)` |
| `scheduled_at` | `TIMESTAMPTZ` | NOT NULL, mốc thực tế theo clinic timezone |
| `state` | `VARCHAR(12)` | NOT NULL, CHECK `PENDING`, `SENT`, `DONE`, `SNOOZED`, `EXPIRED` |
| `snoozed_until` | `TIMESTAMPTZ` | NULL, chỉ có khi `SNOOZED` |
| `snooze_count` | `SMALLINT` | NOT NULL DEFAULT 0, CHECK 0..1 |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT `now()` |
| `handled_at` | `TIMESTAMPTZ` | NULL, thời điểm DONE/EXPIRED |

- Unique `uq_medication_reminder_occurrence(medication_reminder_id, scheduled_at)` ngăn job tạo trùng occurrence.
- Index `idx_medication_occurrence_state_due(state, scheduled_at)` và `idx_medication_occurrence_snooze(state, snoozed_until)` cho scheduler.
- `PENDING → SENT → DONE` hoặc `PENDING → SENT → SNOOZED → SENT → DONE`; hết hạn có thể chuyển `PENDING/SNOOZED → EXPIRED`. Mọi chuyển trạng thái cập nhật có điều kiện trên state hiện tại.

### `medication_reminder_attempt`

Một lần phát thông báo cho occurrence; tối đa attempt 1 (ban đầu) và attempt 2 (snooze):

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| `id` | `BIGINT GENERATED ALWAYS AS IDENTITY` | PK |
| `occurrence_id` | `BIGINT` | NOT NULL, FK `medication_reminder_occurrence(id)` |
| `attempt_no` | `SMALLINT` | NOT NULL CHECK 1..2 |
| `notification_id` | `BIGINT` | NOT NULL UNIQUE, FK `notification(id)` |
| `sent_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT `now()` |

- Unique `uq_medication_reminder_attempt(occurrence_id, attempt_no)`.
- Action API nhận notification id; backend tìm attempt/occurrence tương ứng, xác nhận `notification.user_id = me.id()` và type `MEDICATION_REMINDER` trước khi transition.
- Không đưa action/state vào báo cáo cho bác sĩ; bảng phục vụ state máy nhắc, không phải adherence record.

## 2. Indexes & Constraints

- Mọi FK theo convention hiện có, không cascade delete; lịch sử occurrence/notification không bị xóa dây chuyền.
- `uq_notification_dedupe_key` là unique partial index; sender xử lý conflict bằng insert-on-conflict trả kết quả “đã tồn tại”, không làm fail cả batch.
- Các index trên reminder/occurrence phục vụ job phút một lần; truy vấn patient list sử dụng index FK/appointment hiện có và phải kiểm tra plan khi implement.
- Mốc ngày và `TIMESTAMPTZ` dùng `Asia/Ho_Chi_Minh`; `reminder_time` là local time.

## 3. Migration Script Summary

- Migration kế tiếp tại thời điểm contract: **V49** (đã fetch `origin/main`, HEAD `597d8fa`; migration hiện cao nhất V48). Bắt buộc fetch/kiểm lại ngay trước commit để tránh version collision.
- Upgrade: add nullable dedupe column/index; replace notification type check thêm `MEDICATION_REMINDER`; tạo ba bảng nhắc thuốc + indexes/constraints. Không backfill bắt buộc và không sửa/xóa migration cũ.
- Downgrade: Flyway SQL migration không có undo tự động. Nếu cần rollback, migration tiến về phía trước phải xóa các bảng mới/index/column sau khi xác nhận không cần giữ cấu hình/lịch sử; không chạy rollback thủ công trên DB đã áp dụng.
- Test migration chỉ trên DB tạm `qa_*`; không khởi động backend/test trước khi xác minh `DB_URL` gồm host và database name.
