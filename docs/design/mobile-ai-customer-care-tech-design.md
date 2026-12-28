# TECHNICAL DESIGN: Lô 3 — Login-First, Trợ lý AI Cá nhân hóa từ Hồ sơ & Trung tâm Chăm sóc Khách hàng (`mobile-ai-customer-care`)

- **Target Component/Layer:** Mobile App (`mobile/` — Flutter `3.47.5`, Dart `3.13.4`) & QA Seed Script (`scripts/seed-mobile-qa.ps1`). Không sửa đổi `backend/` hay `web/`.
- **Database Schema Changes:** Không thay đổi (`needs_db_detail: false`, `needs_api_detail: false`).

---

## 1. Architecture & ADR Decisions (First Principles)

1. **Cổng Điều hướng `Login-First` Reactive trên `GoRouter` (`AC-01`, `AC-02`):**
   - *Yêu cầu:* Chưa đăng nhập `PATIENT` thì vào thẳng `/login`, không bao giờ nháy vào 4 Tab hay lộ dữ liệu phiên cũ; đăng nhập/đăng ký xong vào `/assistant`; đăng xuất hoặc gặp `401` đá thẳng về `/login`.
   - *Quyết định:*
     - `AuthSessionNotifier.build()` khởi đầu ở trạng thái `AuthSessionState.checking()` cho tới khi `restoreSession()` đọc xong `TokenStorage` (nếu `TokenStorage` trống thì chuyển sang `guest` trong `< 1ms`).
     - Chuyển `MediScheduleApp` sang `ConsumerStatefulWidget`, tạo một `ValueNotifier<AuthSessionState>` cầu nối với `ref.listen(authSessionProvider, ...)` làm `refreshListenable` cho `GoRouter` (chỉ tạo `GoRouter` **một lần duy nhất** để không làm mất navigation stack khi state đổi).
     - Hàm `redirect`:
       - Khi `status == checking`: điều hướng giữ ở `/splash` (màn chờ thương hiệu phẳng không nháy).
       - Khi `!isAuthenticated`: chỉ cho phép `/login`, `/register` (và `/showcase` khi `showDebugTools == true`); mọi đường dẫn khác trả về `'/login'`.
       - Khi `isAuthenticated` và đang đứng ở `/splash`, `/login`, `/register`: trả về `'/assistant'`.

2. **Tầng `MsSseClient` Đa nền tảng Thực sự (Native `Dio` Stream vs Web `fetch` `ReadableStream` — `AC-07`, `AC-11`):**
   - *Phát hiện từ mã nguồn `dio_web_adapter` (`5.11.1`):* `BrowserHttpClientAdapter` dùng `XMLHttpRequest` với `responseType = 'arraybuffer'`, dẫn đến việc trình duyệt đệm toàn bộ phản hồi cho tới khi kết nối đóng. Với `GET /api/public/support/stream` (mở 30 phút) và `POST /api/public/ai/chat/stream`, dùng `Dio` trực tiếp trên Chrome Web sẽ bị treo không nhận được sự kiện theo thời gian thực.
   - *Quyết định:* Xây dựng `MsSseClient` tại `mobile/lib/core/network/sse/` với conditional import:
     - `sse_client_io.dart` (`dart.library.io`): Dùng `Dio` `Options(responseType: ResponseType.stream)` + `CancelToken` + bộ tách khung SSE chuẩn (`event:` / `data:` / `\n\n`), cho phép cả Android/iOS lẫn `flutter test` chạy mượt và dễ kiểm thử.
     - `sse_client_web.dart` (`dart.library.js_interop`): Dùng `package:web` (`web.window.fetch` + `ReadableStreamDefaultReader` + `web.AbortController`), hỗ trợ cả `POST` JSON body lẫn header `Authorization: Bearer <jwt>` với độ trễ `0ms` trên Google Chrome `:5176`.

3. **Đính kèm Ảnh Da Đa nền tảng Không Phụ thuộc Symlink Windows (`AC-08`):**
   - *Đánh đổi:* Các plugin có C++ Windows desktop dễ sinh cảnh báo symlink khi máy dev Windows tắt Developer Mode.
   - *Quyết định:* Định nghĩa `PhotoPickerService` trừu tượng (`pickImageBase64()`) với triển khai Web dùng `<input type="file" accept="image/jpeg,image/png,image/webp">` + `<canvas>` thu nhỏ cạnh dài `<= 768px` JPEG (khớp 100% `shrinkPhoto` trong `AiChatWidget.tsx` để luôn `< 1.5 MB`), và triển khai IO đọc tệp ảnh an toàn + kiểm tra kích thước/định dạng, dễ dàng override trong Widget Test.

4. **Bộ Sinh Lời Hỏi Thăm & Gợi Ý Chủ Động từ Hồ sơ (`ProactiveCareEngine` — `AC-04`, `AC-05`):**
   - Kết hợp dữ liệu từ `GET /api/patient/records/summary`, `GET /api/patient/medication-reminders`, `GET /api/patient/appointments` và `GET /api/patient/visit-reviews`:
     - **Ưu tiên 1 (Đang trong liệu trình uống thuốc / vừa có đơn thuốc mới):** Sinh thẻ hỏi thăm *"Gần đây bạn khám [diagnosis] và đang dùng thuốc [drugName]. Hôm nay bạn cảm thấy thế nào sau khi uống thuốc?"* + 3 chip phản hồi nhanh.
     - **Ưu tiên 2 (Có xét nghiệm cờ `HIGH` / `LOW`):** Gợi ý giải thích chỉ số xét nghiệm bất thường & hướng theo dõi.
     - **Ưu tiên 3 (Có hẹn tái khám `followUpDate`):** Nhắc chuẩn bị tái khám với bác sĩ đã điều trị.
     - **Fallback (Bệnh nhân mới chưa có bệnh án):** Lời chào đồng hành cho bệnh nhân mới + chip hỏi AI / hỏi bác sĩ trực / chat CSKH.
   - Tách biệt thẻ nhắc **Đánh giá chất lượng sau lượt khám (`DONE` trong `<= 30` ngày chưa đánh giá)** ngay khu Chăm sóc khách hàng.

---

## 2. Processing Flow / Sequence

1. **Khởi động & Đăng nhập (`AC-01`, `AC-02`):**
   - `App` mở → `AuthSessionState.checking` (`/splash`) → đọc `TokenStorage`. Không có token → `/login`. Có token → `GET /api/auth/me` (`PATIENT`) → `/assistant`.
2. **Màn Home `Trợ lý & CSKH` (`AC-03`, `AC-04`, `AC-05`, `AC-10`, `AC-14`):**
   - Đã gỡ bỏ hoàn toàn `specialtiesProvider` grid 2×2 và khung mô tả triệu chứng cũ khỏi `AssistantHomeScreen`.
   - Tải song song: `patientCareOverviewProvider` (`/patient/records/summary` + `/patient/medication-reminders`), `supportThreadProvider` (`/public/support/conversation` lấy `customerUnread`), `visitReviewsProvider` (`/patient/visit-reviews`), `clinicContactProvider` (`/public/site-content/homepage`).
3. **Khung Chat Trợ lý AI (`/ai-chat` — `AC-06`..`AC-09`):**
   - Giữ tối đa `10` tin gần nhất (`role: user | assistant`, `content <= 1000` ký tự) gửi lên `POST /api/public/ai/chat/stream` với `{messages, image?, usePatientContext}`.
   - Nhận `event: delta` → ghép chữ trực tiếp vào bong bóng đang trả lời; nhận `event: done` → parse `ChatReply` (`reply`, `specialty`, `emergency`, `doctors`, `booking`); nhận `event: error` hoặc HTTP `4xx`/`5xx` → hiện thông báo tiếng Việt + nút **"Thử lại"** + nút **"Chat với Nhân viên CSKH"**.
   - Trên thẻ `BookingDraft`: bấm **"Xác nhận đặt lịch ngay"** gọi `POST /api/bookings` → thêm tin xác nhận `"Đã đặt lịch thành công. Mã lịch ..."` + mở `QrPassSheet` và làm mới `myAppointmentsProvider`.
4. **Khung Chat Nhân viên CSKH (`/support-chat` — `AC-10`, `AC-11`):**
   - Mở màn hình → `GET /api/public/support/conversation` → nếu `customerUnread > 0` gọi `POST /api/public/support/read` → mở kết nối `MsSseClient` tới `GET /api/public/support/stream` với `Authorization: Bearer <jwt>`.
   - Khi nhận `event: message` từ SSE → parse `CustomerMessage`, chèn không trùng `id` vào danh sách tin nhắn, cuộn xuống cuối và gọi `/public/support/read` nếu tin từ `STAFF`.
   - Đóng màn hình (`dispose`) → hủy ngay stream SSE để giải phóng hạn mức `MAX_PER_CUSTOMER = 3` trên `SupportEventHub`.
5. **Đánh giá Sau Lượt Khám (`VisitReviewSheet` — `AC-12`, `AC-13`):**
   - Đối chiếu các lịch `DONE` trong `myAppointmentsProvider` (có `today <= visitDate + 30 ngày` và `patientId != null`) với danh sách `GET /api/patient/visit-reviews`.
   - Gửi `POST /api/patient/visit-reviews` (`{appointmentId, serviceScore, doctorScore, comment?}`). Nếu `serviceScore <= 3 || doctorScore <= 3` → hiển thị hộp cầu thị kèm nút mở thẳng `/support-chat`.

---

## 3. API Contract Overview (Tái sử dụng 100% Backend `:8085`)

| Nhóm | Method & Endpoint | Auth | Mục đích |
|---|---|---|---|
| Hồ sơ AI | `GET /api/patient/records/summary` | `PATIENT` | Lấy chẩn đoán, thuốc, xét nghiệm đã ký để sinh gợi ý chủ động |
| Đơn đang uống | `GET /api/patient/medication-reminders` | `PATIENT` | Lấy các thuốc còn trong đợt điều trị (`courseEndsOn >= today`) |
| AI Stream | `POST /api/public/ai/chat/stream` | `PATIENT` (JWT) | SSE `delta` / `done` / `error` có `usePatientContext` & `image` |
| Đặt lịch 1 chạm | `POST /api/bookings` | `PATIENT` | Chốt `BookingDraft` từ AI thành lịch hẹn thật |
| CSKH Hội thoại | `GET /api/public/support/conversation` | `PATIENT` (JWT) | Tải lịch sử chat CSKH & `customerUnread` |
| CSKH Gửi tin | `POST /api/public/support/messages` | `PATIENT` (JWT) | Gửi tin nhắn (`<= 2000` ký tự) tới đội ngũ CSKH |
| CSKH Đã đọc | `POST /api/public/support/read` | `PATIENT` (JWT) | Đánh dấu đã đọc tin trả lời của nhân viên (`204`) |
| CSKH Stream | `GET /api/public/support/stream` | `PATIENT` (JWT) | SSE `event: message` nhận tin trả lời trực tiếp từ nhân viên |
| Đánh giá khám | `GET / POST /api/patient/visit-reviews` | `PATIENT` | Danh sách đánh giá đã gửi & gửi đánh giá mới (`1–5 sao`) |
| Thông tin PK | `GET /api/public/site-content/homepage` | Public | Lấy `intro.hotline`, `workingHours`, `address` |

---

## 4. Permission Model & Security

- Mọi màn hình nghiệp vụ đều nằm sau cổng `Login-First` (`role == PATIENT`).
- Vì luôn có `JWT` `PATIENT`, khi gọi `/api/public/support/**` ứng dụng **luôn đính kèm `Authorization: Bearer <jwt>`** (không gửi `X-Visitor-Token`), nhờ đó Backend định danh chính xác `CustomerIdentity.patient(me.id())` và nhân viên CSKH trên cổng Web thấy ngay Họ tên, SĐT, Email thật của bệnh nhân!
- Khi đăng xuất hoặc bị `401`: đóng mọi stream SSE đang mở, xóa `JWT`, xóa hội thoại AI trong RAM, tắt cờ tạm và quay về `/login`.

---

## 5. Risks & Edge Cases

1. **Rò rỉ kết nối SSE (`MAX_PER_CUSTOMER = 3`, `streamsPerIp = 10`):** Luôn gọi `subscription.cancel()` (kích hoạt `AbortController.abort()` / `CancelToken.cancel()`) trong `dispose()` của màn hình/notifier và khi đăng xuất.
2. **Dịch vụ `Ollama` chưa bật (`503 AI_UNAVAILABLE`):** Bắt cả lỗi HTTP trước khi mở stream (trả JSON `{code, message}`) lẫn `event: error` giữa stream để hiển thị rõ nút **"Thử gửi lại"** và **"Chat với Nhân viên CSKH"**.
3. **Đua trạng thái khi khởi động (`checking` vs `guest`):** Giữ ở `/splash` trong vài mili-giây kiểm tra `TokenStorage` để người đã đăng nhập không bị nháy màn hình `/login`, và người chưa đăng nhập vào thẳng `/login` không nháy màn hình Home.

---

## 6. SA Self-Review & Traceability (`AC-01` → `AC-16`)

- `AC-01`, `AC-02`, `GĐ-01` → §1.1 (`GoRouter` Login-First Gate + dọn sạch view Guest trên các Tab & Booking Wizard).
- `AC-03`, `AC-04`, `AC-05`, `GĐ-04` → §1.4 & §2.2 (`AssistantHomeScreen` mới + `ProactiveCareEngine`).
- `AC-06`..`AC-09`, `GĐ-02`, `GĐ-03` → §1.2, §1.3 & §2.3 (`MsSseClient`, `PhotoPickerService`, `AiChatScreen` + `BookingDraft` 1 chạm + cảnh báo `115`).
- `AC-10`, `AC-11` → §1.2 & §2.4 (`SupportChatScreen` + SSE `/public/support/stream` + Human Handoff từ AI).
- `AC-12`, `AC-13` → §2.5 (`VisitReviewSheet` + nối CSKH khi điểm `<= 3 sao`).
- `AC-14` → §2.2 & §3 (`clinicContactProvider`).
- `AC-15` → Bổ sung `medical_record` đã ký, `prescription` (`DISPENSED`) + `prescription_item` còn hạn uống và `support_conversations` + `support_messages` từ nhân viên lễ tân/admin vào `scripts/seed-mobile-qa.ps1`.
- `AC-16` → Đảm bảo `elevation: 0`, nút/sao `>= 48dp`, kiểm thử `textScaler = 1.3` trên `360×800`.

