---
trigger: always_on
description: Enforce mandatory 4-gate workflow (route-task, HANDOFF, BA spec, QA Pass/Fail matrix) before editing product code and keep local Docker startup safe without ollama.
---

## Cổng quy trình bắt buộc (MediSchedule)

Trước khi sửa bất kỳ file code sản phẩm nào (kể cả sau `/compact` hoặc khi user đã chốt yêu cầu):

1. **Khởi động task**: chạy `python .claude/scripts/handoff.py status`, đọc `.claude/skills/route-task/SKILL.md`, khai báo `📋 Flow | 📍 Skill | 🧭 Mô hình` và **dừng chờ user xác nhận**.
2. **Trước khi sửa file code đầu tiên**:
   - Với **Flow C / Full** (đổi schema, API contract, quyền, hoặc > 5 file): bắt buộc tạo `docs/tasks/<ten-task>-ba-spec.md` (AC, API contract, edge cases) và `HANDOFF` (`handoff.py new ...`).
   - Chưa có spec / chưa được xác nhận → **không được gọi tool sửa code**.
3. **Sau khi code xong (QA bắt buộc)**:
   - Chạy unit test liên quan + `npm run typecheck` (nếu sửa FE).
   - Kiểm thử trực tiếp API/DB/phân quyền (`401`, `403`, happy path, case lỗi `400`/`404`/`409`, kiểm tra không sinh dữ liệu trùng) và **dọn sạch dữ liệu test** sau khi chạy.
   - Báo cáo **bảng kết quả Pass/Fail** và ghi vào mục QA của file spec `docs/tasks/*.md`.
4. **Đóng task**: đối chiếu `git diff` với AC trong file spec và cập nhật trạng thái `HANDOFF`.

## Lưu ý môi trường Docker local
- Không bật `ollama` khi khởi động Docker cho `medischedule`: dùng `docker compose stop ollama; docker compose up -d postgres redis minio`.
