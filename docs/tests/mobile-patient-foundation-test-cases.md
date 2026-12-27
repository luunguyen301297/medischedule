# TEST CASES & QA REPORT: Lô 1 — `mobile-patient-foundation`

- **Feature:** `mobile-patient-foundation`
- **BA Spec:** `docs/tasks/mobile-patient-foundation-ba-spec.md`
- **Tech Design:** `docs/design/mobile-patient-foundation-tech-design.md`
- **UX Spec:** `docs/design/mobile-patient-foundation-ux-spec.md`
- **Cổng kịch bản:** Kịch bản tự duyệt theo checklist §3.4 (2026-12-26) — đạt đủ 5/5 mục.
- **Verdict tổng thể:** **PASSED (100%)**

---

## 1. Tự chấm Cổng Kịch bản 5 mục (`PROJECT/qa-process.md`)

1. **Mọi AC có ánh xạ tầng test:** Đạt (`AC-01` → `AC-08` đều có dòng ánh xạ rõ ràng bên dưới).
2. **AC có logic xác thực / phân quyền / lỗi API có test tự động:** Đạt (`AC-04`, `AC-06`, `AC-07` đều có Unit/Widget Test tự động + kiểm chứng HTTP thực với Backend `:8085`).
3. **AC kiểm chứng trực quan có steps + expected rõ ràng:** Đạt (`AC-01`, `AC-08`).
4. **Không còn AC mơ hồ:** Đạt (`0` mục cần hỏi lại).
5. **Endpoint Backend:** Không thêm/sửa endpoint Backend nào; đã thực hiện kiểm chứng end-to-end qua HTTP thật tới `GET /api/public/specialties`, `POST /api/auth/login`, `POST /api/auth/register`, `GET /api/auth/me`, `GET /api/admin/specialties`.

---

## 2. Bảng ánh xạ AC → Tầng kiểm thử → Kết quả

| Mã AC | Tóm tắt tiêu chí nghiệm thu | Tầng kiểm thử | File & Test case | Kết quả |
|---|---|---|---|---|
| **AC-01** | Mở app chế độ Khách vào thẳng khung 4 Tab AI-first (`Trợ lý y tế` mặc định), không ép đăng nhập | Widget + Chạy thật | `mobile/test/widget_test.dart` (`AC-01 & AC-02`) + Chrome `:5175` | **PASS** |
| **AC-02** | Tab `Trợ lý y tế` hiển thị `MsSkeleton` rồi tải danh sách chuyên khoa thực từ `GET /api/public/specialties` | Widget + Chạy thật | `mobile/test/widget_test.dart` (`AC-01 & AC-02`) + Backend `:8085` (10 chuyên khoa) | **PASS** |
| **AC-03** | Hiển thị trạng thái rỗng tiếng Việt + nút `Tải lại` khi danh sách chuyên khoa rỗng `[]` | Widget | `mobile/test/widget_test.dart` (`AC-03`) | **PASS** |
| **AC-04** | Đọc đúng `{code, message, fields}` tiếng Việt của Backend hoặc `"Không kết nối được máy chủ"` + nút `"Thử lại"` hoạt động | Unit + Widget + HTTP | `mobile/test/auth_and_network_test.dart` & `mobile/test/widget_test.dart` (`AC-04`) | **PASS** |
| **AC-05** | Chế độ Khách chuyển qua `Lịch hẹn` & `Hồ sơ khám` hiển thị thẻ hướng dẫn thân thiện kèm nút dẫn sang Đăng nhập | Widget | `mobile/test/widget_test.dart` (`AC-05`) | **PASS** |
| **AC-06** | Lưu/khôi phục `JWT` bảo mật cho `PATIENT`, tự động xóa `JWT` và chuyển về Khách khi gặp `401` | Unit + HTTP | `mobile/test/auth_and_network_test.dart` (`AC-06`) + `/api/auth/me` (`200` / `401`) | **PASS** |
| **AC-07** | Chặn tài khoản nhân viên (`role != PATIENT`), xóa ngay token và hiện đúng câu thông báo tiếng Việt quy định | Unit | `mobile/test/auth_and_network_test.dart` (`AC-07`) | **PASS** |
| **AC-08** | Giao diện phẳng (`elevation = 0`), duy nhất màu nhấn `#0E7490`, nút/ô chọn `>= 48dp`, không tràn chữ ở `textScaler = 1.3` trên cả `UI Kit Showcase` | Widget + Chạy thật | `mobile/test/widget_test.dart` (`AC-08`) + Chrome `:5175` | **PASS** |

---

## 3. Output Kiểm thử Tự động (`flutter analyze` & `flutter test`)

```text
Analyzing mobile...
No issues found! (ran in 19.9s)

00:00 +0: loading D:/medischedule/mobile/test/auth_and_network_test.dart
00:00 +1: AC-04: Đọc đúng {code, message, fields} tiếng Việt từ Backend
00:00 +2: AC-04: Trả thông báo mặc định tiếng Việt khi mất kết nối mạng
00:00 +3: AC-06: Giữ phiên hợp lệ cho PATIENT và tự xóa JWT + về Guest khi gặp 401
00:00 +4: AC-07: Chặn tài khoản nhân viên (DOCTOR / ADMIN) dùng nhầm app Bệnh nhân và xóa ngay token
00:01 +5: AC-01 & AC-02: Mở app chế độ Khách vào thẳng Trợ lý y tế (AI-first), hiện Skeleton rồi tải danh mục chuyên khoa thực
00:04 +6: AC-03: Hiển thị trạng thái rỗng tiếng Việt và nút Tải lại khi danh mục chuyên khoa rỗng
00:05 +7: AC-04: Hiển thị thông báo lỗi tiếng Việt và nút Thử lại hoạt động được khi API lỗi
00:05 +8: AC-05: Chế độ Khách chuyển qua Lịch hẹn & Hồ sơ khám hiển thị thẻ hướng dẫn thân thiện
00:06 +9: AC-08: Giao diện phẳng (elevation = 0), màu nhấn duy nhất #0E7490, nút >= 48dp và không tràn chữ ở textScaler = 1.3 trên cả UI Kit Showcase
00:08 +9: All tests passed!
```

---

## 4. Nghiệm thu Chạy thật (Backend `:8085` + Flutter Web `:5175` trên Google Chrome)

- **Hạ tầng:** `postgres` (`:5435`, DB `medischedule`), `redis` (`:6390`), `minio` (`:9010`) đang chạy; `ollama` đã tắt theo đúng quy ước local.
- **Kiểm thử API & Phân quyền trực tiếp trên `:8085`:**
  - `GET /api/public/specialties` → `200 OK` (trả đủ 10 chuyên khoa đang hoạt động).
  - `GET /api/auth/me` (không token) → `401 Unauthorized`.
  - `POST /api/auth/login` (sai thông tin) → `401` (`code: BAD_CREDENTIALS`, `message: "Tài khoản hoặc mật khẩu không đúng"`).
  - `POST /api/auth/login` (rỗng) → `400` (`code: VALIDATION_ERROR`, trả đủ `fields.login`, `fields.password`).
  - `POST /api/auth/register` (tài khoản test tạm) → `201 Created` (`role: PATIENT`); gọi lặp lại → `409 Conflict` (`code: EMAIL_EXISTS`, `message: "Email đã được sử dụng"`).
  - `GET /api/auth/me` (token `PATIENT`) → `200 OK` (`role: PATIENT`).
  - `GET /api/admin/specialties` (token `PATIENT`) → `403 Forbidden`.
  - **Dọn dữ liệu test:** Đã xóa sạch bản ghi `patient` và `users` tạm trong Postgres (`Remaining temp QA users = 0`).
- **Chạy thật trên Google Chrome:** Flutter Web Server khởi chạy tại `http://localhost:5175` (`HTTP 200`, khớp `CORS_ORIGINS` của Backend `:8085`) và đã mở trực tiếp trên Google Chrome.
