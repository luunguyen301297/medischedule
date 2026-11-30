# TEST PLAN (kịch bản — bước 1/2): Chat chăm sóc khách hàng — CSKH (`support-chat`)

- **Trạng thái:** Chờ phiên task duyệt kịch bản. Chưa có diff (dev đang code song song) — tên lớp/method test dưới đây
  là dự kiến. Khi nhận "DUYỆT" kèm diff, QA đối chiếu test dev đã viết: AC nào dev đã có test cùng hành vi thì bảng §2
  trỏ sang test dev; test QA chỉ phủ nhánh còn thiếu và viết vào **cùng lớp test của dev** (không tạo lớp "bản QA").
- **Nguồn:** BA spec `docs/tasks/support-chat-ba-spec.md` (AC-01…AC-27, §4 hồi quy, GĐ-01…GĐ-10) · design
  `docs/design/support-chat-tech-design.md` (§2.2, §3, §4, §6, §8) · TL review `docs/reviews/design-review-support-chat.md`
  (action item 1–4).
- **Reviewer:** QA Engineer (session support-chat-qa)

## 0. Phạm vi & chiến lược

Chỉ test chức năng mới và chỗ bị diff chạm (qa-process.md "Phạm vi test"):

| Vùng | Lý do vào phạm vi |
|---|---|
| Module mới `vn.medischedule.support`: `SupportChatService`, `CustomerIdentity`, `SupportEventHub`, `VisitorRateLimiter`, `SupportConversationRepository.claim / search`, `SupportCustomerController` (`/api/public/support/**`), `SupportStaffController` (`/api/support/**`) | Mới |
| Migration `V<n>__support_chat.sql`: dòng `roles` SUPPORT, 2 bảng, CHECK, unique partial index | Schema |
| `auth`: `RoleCode.SUPPORT`, `AuthService.briefs`, `SecurityConfig` (ASYNC/ERROR dispatch, CORS `X-Visitor-Token`) | Đổi — `SecurityConfig` chạm mọi request |
| `AppProperties.Support` + `application.yml` (`newConversationsPerIp`, `ipWindowMinutes`, `messagesPerMinute`), `@EnableScheduling` | Mới |
| Web `shared/api/sse.ts`, `features/support/*`, `AdminLayout`, `AdminRoutes`, `HomePage`, `LandingLayout`, `ROLE_LABEL`, `STAFF_ROLES`, `StaffPage` | Chỉ quan sát được qua UI → Thủ công + bước Chạy thật |
| Hồi quy (spec §4): đăng nhập + chuyển hướng theo vai trò, quyền khu quản trị ADMIN/RECEPTIONIST, tạo/sửa nhân viên, trang chủ + đặt lịch khi ô chat mở (màn hẹp) | Điểm chạm có sẵn |

Ngoài phạm vi: chatbot, ảnh/tệp, mobile, thống kê, email/SMS (spec §1); module `booking`, `clinic`, `emr` (không đổi theo
design — xác nhận lại theo diff).

**Tầng test**

| Tầng | Dùng cho | Ghi chú |
|---|---|---|
| Unit (Mockito, `Clock` cố định nếu service dùng) | Trim/validate body, cắt preview 200 ký tự, chuyển trạng thái (CLOSED → NEW khi khách nhắn, CLOSED → OPEN khi nhân viên nhắn, không đổi người phụ trách), thứ tự kiểm (rate limit trước/sau validate), `VisitorRateLimiter` cửa sổ thời gian, hash `sha256` + kiểm dạng UUID của mã khách, `SupportEventHub` bỏ emitter lỗi, DTO khách không có thông tin nhân viên | Không nạp app |
| Integration (`@SpringBootTest` + `MockMvc`, **không** `@Transactional` trên lớp, DB `qa_support_chat`) | Mọi endpoint mới qua HTTP, phân quyền 400/401/403/404/429, quyền sở hữu hội thoại (AC-13), race (AC-18, TL item 2, R4), mở lại/đóng, migration | Đăng nhập thật qua `/api/auth/login`; reset `VisitorRateLimiter` + đặt `remoteAddr` riêng mỗi test (giống `WebBookingIntegrationTest`) |
| Integration SSE (`@SpringBootTest(webEnvironment = RANDOM_PORT)` + `java.net.http.HttpClient` đọc stream) | Nhận event `message` / `conversation` sau khi gửi tin; ASYNC dispatch không 401 (R3, TL item 4) | MockMvc không chạy lại filter chain khi async dispatch như Tomcat thật, nên ca R3 cần cổng thật. Nếu dev đã test stream bằng MockMvc `asyncStarted()` thì QA bổ sung ca cổng thật vào cùng lớp |
| Thủ công (Chạy thật trên `:5175` + backend dev) | Ô chat, badge, realtime giữa hai phiên, mất kết nối, điều hướng theo vai trò, menu, ô chat nổi, màn hẹp | Web chưa có runner test (`web/package.json` không có vitest/jest/playwright) → logic `sse.ts` (tách event, nối lại) chỉ kiểm thủ công; `npm run typecheck` bắt buộc |

**Luồng dữ liệu cho integration (cổng mục 5):**

- Tài khoản: bệnh nhân **P**, **P2** đăng ký qua `POST /api/auth/register`; nhân viên CSKH **CS1**, **CS2** do `admin` tạo
  qua `POST /api/admin/users` (role `SUPPORT`) — chính luồng AC-25; `admin`, bác sĩ, dược sĩ, lễ tân dùng tài khoản seed
  (hoặc tạo qua `POST /api/admin/users` nếu seed không đủ vai trò). Tất cả đăng nhập qua `/api/auth/login` lấy JWT thật.
- Khách vãng lai **V1**, **V2**: `UUID.randomUUID()` gửi header `X-Visitor-Token`, mỗi test một mã mới.
- Hội thoại và tin **chỉ** tạo bằng `POST /api/public/support/messages` (khách) và
  `POST /api/support/conversations/{id}/messages` (nhân viên); không chèn `support_*` bằng SQL trước lệnh gọi. SQL chỉ dùng
  để kiểm (đọc cột `staff_unread`, `customer_unread`, `assignee_id`, `visitor_token_hash`) và dọn ở `@AfterEach`
  (xoá theo `conversation_id` của test + user có email/SĐT tiền tố riêng).
- Chi tiết / danh sách / tin được gọi qua HTTP trên hội thoại vừa tạo bởi luồng trước (không `@Transactional`) để lộ
  `LazyInitializationException` nếu controller map `assignee` / `patient` ngoài transaction (`open-in-view: false`).

## 1. Test cases

Ký hiệu tầng: **U** Unit · **I** Integration (MockMvc/HTTP) · **S** Integration SSE (cổng thật) · **M** Thủ công.
Endpoint khách viết tắt `pub/…` = `/api/public/support/…`; endpoint nhân viên `sup/…` = `/api/support/…`.

### 1.1 Ô chat phía khách — gửi, nhận diện, lịch sử (AC-01 … AC-07)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-01 | I | V1 (không JWT, có `X-Visitor-Token`) `POST pub/messages {body:"Xin chào"}` → `GET pub/conversation` | 2xx, trả `CustomerMessage {id, sender:"CUSTOMER", body, createdAt}`; `GET` trả `conversation {id, status:"NEW", customerUnread:0}` + 1 tin. DB: `visitor_token_hash` = sha256 hex của mã (64 ký tự, **không** lưu mã gốc), `patient_user_id` null, `staff_unread = 1` |
| TC-02 | I | Không JWT, không header `X-Visitor-Token` gọi `POST pub/messages`, `GET pub/conversation`, `POST pub/read`, `GET pub/stream`; lặp lại với header = `abc` (không phải UUID) | 400 `VISITOR_TOKEN_REQUIRED` cả 8 lệnh; không tạo dòng `support_conversations` |
| TC-03 | M | Mở `/` chưa đăng nhập, bấm nút chat góc phải dưới | Ô chat mở có lời chào + ô nhập; gõ "Xin chào" + Enter → tin hiện ngay, không hỏi tên/SĐT/đăng nhập. Shift+Enter xuống dòng, không gửi |
| TC-04 | I | P đăng nhập, `POST pub/messages` (chỉ JWT) → `admin` `GET sup/conversations` và `GET sup/conversations/{id}` | Hội thoại `patient_user_id = P.id`, `visitor_token_hash` null; summary `customerKind = PATIENT`, `customerName` = họ tên P; detail `customer {kind:PATIENT, fullName, phone, email}` khớp tài khoản P |
| TC-05 | M | Đăng nhập P → trang chủ kèm đặt lịch, mở ô chat, gửi tin; `admin` mở "Chat CSKH" | Hội thoại hiện tên P; khung bên phải có họ tên, SĐT, email P |
| TC-06 | S | V1 đã có hội thoại mở `GET pub/stream`; CS1 `POST sup/conversations/{id}/messages {body:"Chào bạn"}` | Stream khách nhận `event: message` trong ≤ 3 s, `data` có `sender:"STAFF"`, `body`, **không** có khoá `staffId`, `staffName`; response header `Content-Type: text/event-stream`, `Cache-Control: no-cache`, `X-Accel-Buffering: no` |
| TC-07 | M | Phiên 1: khách vãng lai mở ô chat. Phiên 2 (tab khác, đăng nhập `admin`): trả lời hội thoại đó | Trong vài giây tin trả lời hiện trong ô chat phiên 1, không tải lại trang |
| TC-08 | I | V1 gửi 1 tin; CS1 trả lời 2 tin → V1 `GET pub/conversation` → `POST pub/read` → `GET pub/conversation` | Trước read `customerUnread = 2`; read trả 204; sau read `customerUnread = 0` |
| TC-09 | M | Khách thu nhỏ ô chat; nhân viên trả lời 2 tin | Nút chat hiện badge `2` trong vài giây; mở ô chat → badge biến mất; tải lại trang → không hiện badge lại |
| TC-10 | I | V1 gửi 2 tin, CS1 trả lời 1 tin → V1 gọi lại `GET pub/conversation` với **cùng mã** (mô phỏng tải lại trang) rồi gửi tiếp 1 tin | Trả đủ 3 tin, thứ tự cũ → mới (theo `id`), `hasMore = false`; tin thứ 4 vào **cùng** hội thoại (một dòng `support_conversations` cho mã đó — GĐ-06) |
| TC-11 | I | Phân trang phía khách: CS1 gửi 55 tin vào hội thoại V1 → `GET pub/conversation?size=50` → `GET pub/conversation?before=<id tin cũ nhất>&size=50` | Trang 1: 50 tin mới nhất (cũ → mới), `hasMore = true`; trang 2: phần còn lại, `hasMore = false`; không trùng, không thiếu |
| TC-12 | M | Khách vãng lai chat 2 tin → F5; đóng tab, mở lại `/` | Ô chat hiện lại hội thoại cũ, gửi tiếp được. Xoá `localStorage` key `ms.supportVisitor` → ô chat trống (GĐ-01) |
| TC-13 | I | P gửi 1 tin với JWT lần 1 → đăng nhập lại lấy JWT lần 2 (mô phỏng máy khác, không gửi `X-Visitor-Token`) → `GET pub/conversation` → gửi tiếp | Thấy tin cũ; tin mới vào cùng hội thoại (`patient_user_id` unique — một dòng) |
| TC-14 | M | P chat ở trình duyệt 1; xoá `localStorage` + đăng nhập lại P (mô phỏng thiết bị khác) | Ô chat hiện hội thoại cũ của tài khoản |
| TC-15 | I | V1 gửi "tin vãng lai" → P (chưa có hội thoại) gọi `GET pub/conversation` với JWT **và** header `X-Visitor-Token = V1` → P gửi "tin tài khoản" (vẫn kèm cả hai) | `GET` đầu trả `conversation: null`, `messages: []` (không thấy tin vãng lai); P gửi tạo hội thoại riêng `patient_user_id = P.id`; hội thoại V1 không đổi (`patient_user_id` vẫn null). `admin GET sup/conversations` có **cả hai** hội thoại (GĐ-02 không gộp) |
| TC-16 | M | Khách vãng lai chat → đăng nhập P (cùng trình duyệt) → mở ô chat | Thấy hội thoại của tài khoản (hoặc trống nếu P chưa chat), không thấy tin vãng lai; `admin` vẫn thấy hội thoại "Khách #<id>" cũ |

### 1.2 Ô chat phía khách — biên & lỗi (AC-08 … AC-11)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-17 | I | V1 `POST pub/messages` với body `""`, `"   \n\t "`, thiếu `body`; CS1 `POST sup/…/messages` với `"   "` | 400 (lỗi validate, `fields.body` có thông báo); không lưu tin, `staff_unread`/`last_message_at` không đổi |
| TC-18 | I | V1 gửi body đúng 2.000 ký tự; body 2.001 ký tự; body `"  abc  "`; body 2.000 ký tự có dấu tiếng Việt + emoji gõ tay (`😊`) | 2.000 → 2xx; 2.001 → 400 với thông báo nêu giới hạn 2.000; `"  abc  "` lưu `"abc"`; tiếng Việt + emoji lưu đúng ký tự (so sánh chuỗi sau GET). **Ghi chú:** đếm 2.000 theo `String.length()` (UTF-16) của Java và `length()` của Postgres (code point) khác nhau với emoji — test có ca 1.999 ký tự + 1 emoji để xem BE và DB có cùng kết quả (không 500 do vượt `VARCHAR(2000)`) |
| TC-19 | U | `SupportChatService` (mock repo): body có khoảng trắng hai đầu; body 250 ký tự | Lưu body đã trim; `last_message_preview` cắt còn 200 ký tự |
| TC-20 | M | Ô chat: nút gửi khi ô trống / chỉ khoảng trắng; gõ/dán > 2.000 ký tự | Không gửi được (nút vô hiệu hoặc bấm không có tin); bộ đếm hiện `x/2000`, dán quá dài bị cắt ở 2.000 và đếm hiện `2000/2000` — khách thấy rõ giới hạn |
| TC-21 | M | Khách mở ô chat, dừng backend (preview_stop) rồi gửi "tin lỗi"; bật lại backend, bấm "Gửi lại" | Tin hiện trạng thái "Gửi lỗi · Gửi lại", không biến mất; sau "Gửi lại" tin chuyển bình thường, nhân viên thấy **đúng một** tin (không trùng) |
| TC-22 | I | V1 gửi → CS1 trả lời (OPEN, assignee CS1) → CS1 `POST sup/conversations/{id}/close` → V1 gửi "nhắn lại" | Sau close: `status = CLOSED`. Sau tin khách: **cùng** `id` hội thoại, `status = NEW`, `assignee = null`, lịch sử giữ đủ 3 tin + tin mới; `staffUnread ≥ 1`; hội thoại có trong `GET sup/conversations` (mặc định NEW+OPEN) và `?status=NEW` |
| TC-23 | U | `SupportChatService.customerSend` trên hội thoại CLOSED có assignee | Đặt `status = NEW`, `assignee_id = null` trước khi lưu tin |
| TC-24 | I | Khi không có tài khoản SUPPORT nào đăng nhập/không stream nhân viên nào mở: V2 gửi tin | 2xx, tin lưu, hội thoại `NEW` (không phụ thuộc có người trực) |
| TC-25 | M | Khách vãng lai mới gửi tin đầu tiên | Dưới tin hiện "Nhân viên sẽ trả lời sớm nhất có thể"; dòng này vẫn hiện sau tải lại trang cho tới khi có tin STAFF đầu tiên, rồi biến mất (GĐ-03) |

### 1.3 Quyền phía khách (AC-12, AC-13) + TL item 1

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-26 | I | JWT bác sĩ, dược sĩ, lễ tân (và SUPPORT, ADMIN — design "JWT role khác") gọi `POST pub/messages`, `GET pub/conversation`, `POST pub/read`, `GET pub/stream`; thử thêm cả header `X-Visitor-Token` hợp lệ | 403 `SUPPORT_CUSTOMER_ONLY` mọi lệnh (có JWT thì không rơi về vãng lai); không tạo hội thoại |
| TC-27 | M | Đăng nhập `bacsi`, `duocsi`, `letan` → vào `/` / trang sau đăng nhập; `admin` mở `/` | Không có nút ô chat khách ở mọi trang của các vai trò này |
| TC-28 | I | V1 gửi "bí mật V1"; V2 (mã khác) `GET pub/conversation`, `POST pub/read`, gửi tin; P2 `GET pub/conversation` | V2: `conversation: null` (hoặc hội thoại riêng của V2 sau khi gửi) — **không** chứa tin của V1; `read` của V2 không đổi `customer_unread` của V1 (kiểm DB); P2 không thấy tin của P. Không endpoint khách nào nhận id hội thoại (kiểm `pub/conversation?id=<id V1>` vẫn trả hội thoại của chính người gọi) |
| TC-29 | I | V1 / P gọi endpoint nhân viên với id hội thoại của chính mình: `GET sup/conversations/{id}`, `GET sup/conversations/{id}/messages`, `POST sup/conversations/{id}/messages` | Không JWT (V1) → 401; JWT PATIENT → 403 |
| TC-30 | I | TL item 1: gọi `POST pub/messages` với `Authorization: Bearer <JWT hết hạn>` và `Bearer rác` (kèm và không kèm `X-Visitor-Token`) | 401 `UNAUTHORIZED`; không tạo hội thoại vãng lai (JWT hết hạn sinh bằng `JwtService` với thời hạn âm, hoặc ký bằng khoá test) |
| TC-31 | M | Bệnh nhân đăng nhập, sửa `localStorage` cho JWT hết hạn/hỏng rồi gửi tin trong ô chat | Được đưa về trang đăng nhập (`http.ts` xử lý 401), không âm thầm gửi thành khách vãng lai |

### 1.4 Khu quản trị — vào trang, danh sách, chi tiết (AC-14 … AC-16)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-32 | I | CS1 (role SUPPORT) gọi `GET /api/admin/users`, một endpoint lễ tân (`GET /api/reception/appointments`), `GET sup/conversations` | 403, 403, 200 |
| TC-33 | M | Đăng nhập CS1 | Chuyển thẳng `/admin/support`; menu trái **chỉ** có "Chat CSKH"; gõ tay `/admin/staff`, `/admin/bookings`, `/admin/homepage` → không vào được (về `/admin/support` hoặc báo không có quyền); không có nút ô chat nổi (GĐ-07) |
| TC-34 | I | Tạo 3 hội thoại: V1 (tin lúc t1), P (t2), V2 (t3) → V1 gửi thêm tin lúc t4 → `admin GET sup/conversations` | Thứ tự V1, V2, P (theo `lastMessageAt` DESC); mỗi dòng có `customerName` (P: họ tên; vãng lai: `null`), `customerKind`, `lastMessagePreview` = tin cuối, `lastMessageAt`, `staffUnread` đúng số tin khách chưa đọc, `assignee` (null hoặc `{id, fullName}`) |
| TC-35 | I | Bộ lọc: 1 hội thoại NEW, 1 OPEN của CS1, 1 OPEN của CS2, 1 CLOSED → gọi không `status`, `status=NEW`, `status=OPEN`, `status=CLOSED`, `mine=true` (bằng CS1), `status=OPEN&mine=true` (CS2), `page/size` | Không `status` = NEW + OPEN (3); từng trạng thái đúng; `mine=true` chỉ hội thoại `assignee = người gọi`; phân trang đúng `totalElements` |
| TC-36 | M | CS1 mở "Chat CSKH" | Danh sách trái: tên khách (vãng lai hiện "Khách #<id>"), dòng tin cuối, giờ, badge chưa đọc, người phụ trách; Segmented Mới / Đang xử lý / Đã đóng / Của tôi lọc đúng |
| TC-37 | I | P gửi 3 tin → CS1 `GET sup/conversations/{id}` → `GET sup/conversations/{id}/messages` → `POST sup/conversations/{id}/read` → `GET sup/conversations` | Detail có `customer {kind:PATIENT, fullName, phone, email}`; hội thoại vãng lai: `customer {kind:VISITOR}` không có fullName/phone/email; messages đủ 3 tin cũ → mới; sau read `staffUnread = 0` (DB `staff_unread = 0`) |
| TC-38 | I | Phân trang nhân viên: CS1 gửi 55 tin → `GET sup/…/messages?size=50` → `?before=<id>` | Như TC-11, `StaffMessage` có `staffId`, `staffName` |
| TC-39 | I | `GET sup/conversations/999999999`, `/messages`, `/read`, `/close`, `POST /messages` với id không tồn tại | 404 `SUPPORT_CONVERSATION_NOT_FOUND` |
| TC-40 | M | CS1 bấm một hội thoại có badge | Khung phải hiện toàn bộ lịch sử + thông tin khách; badge của hội thoại về 0, tổng badge trên menu giảm |

### 1.5 Trả lời, phụ trách, tranh nhận (AC-17 … AC-19)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-41 | I | V1 gửi (NEW) → CS1 trả lời → CS2 `GET sup/conversations` | `status = OPEN`, `assignee {id: CS1, fullName: tên CS1}`; DB `customer_unread = 1`, `staff_unread = 0` |
| TC-42 | S | CS2 mở `GET sup/stream`; CS1 trả lời hội thoại NEW | Stream CS2 nhận `event: conversation` có `assignee` = CS1, `status = OPEN`, và `event: message` có `staffName` = tên CS1 |
| TC-43 | I | AC-18 race — 10 vòng, mỗi vòng một hội thoại NEW mới: CS1 và CS2 gửi tin cùng lúc (2 thread + `CountDownLatch`) | Mỗi vòng: cả hai 2xx, có đúng 2 tin STAFF mới (`staff_user_id` CS1 và CS2), `assignee_id` là **đúng một** trong hai (không null); `customer_unread` tăng đúng 2; `status = OPEN`; `GET …/messages` trả 2 tin theo `id` tăng dần |
| TC-44 | U | `SupportChatService.staffSend` (mock): `claim` trả 0 (đã có người nhận) | Tin vẫn lưu, không ném lỗi, không gọi đổi assignee lần hai |
| TC-45 | I | Hội thoại OPEN của CS1 → CS2 gửi tin → `GET sup/conversations/{id}`, `GET sup/…/messages` (CS1), `GET pub/conversation` (khách) | Assignee vẫn CS1; mỗi `StaffMessage` có `staffName` đúng người gửi (CS1/CS2); JSON phía khách **không** có khoá `staffId`, `staffName` ở bất kỳ tin nào |
| TC-46 | M | Khách xem tin CS1 + CS2; `admin` xem cùng hội thoại | Khách: mọi tin nhân viên hiện "CSKH MediSchedule"; nhân viên: mỗi tin hiện tên người gửi |
| TC-47 | I | Nhân viên trả lời hội thoại `CLOSED` đã có assignee CS1 (bằng CS2) | `status = OPEN`, assignee vẫn CS1 (design 2.2 nhân viên bước 2) |

### 1.6 Realtime, ô chat nổi, đóng, mất kết nối (AC-20 … AC-23)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-48 | S | TL item 4: CS1 (role SUPPORT) mở `GET /api/support/stream` qua cổng thật; V1 gửi tin | Trong ≤ 3 s nhận `event: message` (sender CUSTOMER) và `event: conversation` có summary + `unreadConversations ≥ 1`; không 401/500 trong log khi stream đóng (client huỷ kết nối) — R3 |
| TC-49 | S | DOCTOR mở `GET /api/support/stream`; không token mở `GET /api/support/stream` | 403; 401 |
| TC-50 | I | 2 hội thoại có tin khách chưa đọc + 1 đã read → `GET sup/unread-count`; CS1 read một hội thoại → gọi lại | `{conversations: 2}` → `{conversations: 1}` (đếm hội thoại, không đếm tin) |
| TC-51 | M | `admin` ở trang "Nhân viên"; phiên khách vãng lai gửi tin | Trong vài giây menu "Chat CSKH" và nút ô chat nổi hiện badge tổng số hội thoại chưa đọc; mở "Chat CSKH" thấy hội thoại lên đầu danh sách |
| TC-52 | M | `admin` ở trang "Nhân viên", bấm nút chat nổi → chọn hội thoại có badge → trả lời | Mở khung nhỏ danh sách rút gọn → khung chat; trả lời gửi được; badge hội thoại về 0; chuyển sang "Chat CSKH" thấy cùng trạng thái đã đọc + tin vừa gửi (không cần tải lại). Ở `/admin/support` nút chat nổi bị ẩn. Network chỉ có **một** request `/api/support/stream` đang mở khi cả trang và ô nổi cùng tồn tại |
| TC-53 | I | AC-21 đồng bộ đọc: CS1 `POST sup/conversations/{id}/read` (từ ô nổi) → `GET sup/conversations` bằng `admin` | `staffUnread = 0` cho cả đội (D5) |
| TC-54 | I | Hội thoại OPEN của CS1 → `POST sup/conversations/{id}/close` → `GET sup/conversations`, `?status=CLOSED` | Trả summary `status = CLOSED`, assignee vẫn CS1; không có trong danh sách mặc định; có trong `CLOSED` |
| TC-55 | S | V1 mở `GET pub/stream`; CS1 đóng hội thoại của V1 | Stream khách **không** nhận event nào trong 2 s sau close (chỉ có `: ping` nếu tới chu kỳ); V1 gửi tiếp được (TC-22) |
| TC-56 | M | CS1 bấm "Đóng hội thoại" | Trạng thái "Đã đóng", hội thoại rời bộ lọc mặc định; phía khách không có thông báo gì, vẫn nhắn được, hội thoại quay lại "Mới" |
| TC-57 | M | `admin` mở hội thoại V1 ở "Chat CSKH"; dừng backend ~10 s; trong lúc đó không gửi gì; bật lại backend; ngay sau khi backend lên (trước khi stream nối lại xong) gửi 2 tin từ phiên khách; kiểm cả trường hợp gửi tin bằng API khi stream nhân viên đang rớt | Không tải lại trang: sau khi nối lại, danh sách và khung chat hiện đủ các tin bị lỡ (client refetch khi `onOpen`); badge đúng; không lặp tin |
| TC-58 | M | Tương tự TC-57 phía khách vãng lai (ô chat đang mở, nhân viên trả lời khi stream khách đang rớt) | Sau khi nối lại, tin trả lời hiện trong ô chat |
| TC-59 | U | `SupportEventHub`: emitter ném `IOException` khi `send` | Emitter bị gỡ khỏi registry; emitter khác cùng khoá vẫn nhận event; không ném lỗi ra service |
| TC-60 | I | Sự kiện phát **sau commit** (`@TransactionalEventListener(AFTER_COMMIT)`): gửi tin nhân viên vào id không tồn tại (rollback) trong khi stream nhân viên đang mở (S) | Không có event nào tới stream (không đẩy tin chưa commit) |

### 1.7 Phân quyền nhân viên (AC-24)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-61 | I | JWT bác sĩ, dược sĩ, lễ tân, bệnh nhân P gọi cả 8 endpoint `sup/…` (`GET conversations`, `GET {id}`, `GET {id}/messages`, `POST {id}/messages`, `POST {id}/read`, `POST {id}/close`, `GET unread-count`, `GET stream`) trên một hội thoại có thật | 403 cả 32 lệnh; không có tin STAFF mới, trạng thái/unread không đổi (kiểm DB) |
| TC-62 | I | Không token gọi 8 endpoint `sup/…` | 401 cả 8 |

### 1.8 Vai trò CSKH trong quản lý nhân viên (AC-25 … AC-27)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-63 | I | Migration: `SELECT id, code, name FROM roles WHERE code = 'SUPPORT'` | Một dòng `(6, 'SUPPORT', 'CSKH')` |
| TC-64 | I | `admin POST /api/admin/users {role:"SUPPORT", …}` → đăng nhập bằng tài khoản đó → `GET /api/auth/me`; `GET /api/admin/users?group=staff`; `PATCH /api/admin/users/{id}/role {role:"RECEPTIONIST"}` rồi đổi lại `SUPPORT`; `PATCH` một PATIENT sang `SUPPORT` | 201, role `SUPPORT`; `me.role = SUPPORT`; có trong nhóm staff; đổi vai trò nhân viên ↔ CSKH được; PATIENT → SUPPORT bị 400 `ROLE_GROUP_CHANGE` |
| TC-65 | M | `admin` trang "Nhân viên": tạo và sửa nhân viên | Dropdown vai trò có "CSKH"; danh sách hiện tag "CSKH" (màu riêng, theo theme) |
| TC-66 | I | `admin` thực hiện toàn luồng nhân viên: list, detail, trả lời (được gán phụ trách trên hội thoại NEW), read, close, unread-count | Đều 2xx; `assignee = admin` khi admin trả lời đầu tiên |
| TC-67 | M | `admin` đăng nhập vào khu quản trị | Menu có "Chat CSKH" (kèm badge) cùng các menu cũ; có nút chat nổi trên các trang khác `/admin/support`; làm được TC-36, 40, 46, 52, 56 |
| TC-68 | I | CS1 nhận hội thoại (OPEN) → `admin PATCH /api/admin/users/{CS1}/enabled?value=false` → `GET sup/conversations`, `GET sup/conversations/{id}`, `GET …/messages` (bằng CS2) → CS2 gửi tin | Assignee vẫn `{id: CS1, fullName: tên CS1}` (`AuthService.briefs` không lọc tài khoản bị khoá); `staffName` của tin cũ vẫn tên CS1; CS2 gửi 2xx, assignee không đổi; CS1 đăng nhập lại bị từ chối (hành vi cũ) |
| TC-69 | M | Khoá CS1 ở trang "Nhân viên" → CS2 mở hội thoại CS1 phụ trách | Vẫn hiện người phụ trách là CS1; trả lời được |

### 1.9 Chống spam, đồng thời, migration (GĐ-09, TL item 2, R4, R6)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-70 | I | Cùng một hội thoại V1 gửi 11 tin liên tiếp trong 60 s (cùng `remoteAddr`); lặp với bệnh nhân P | Tin 1–10 → 2xx; tin 11 → 429 `RATE_LIMITED` (thông báo tiếng Việt bảo chờ); tin thứ 11 không lưu. Áp cả bệnh nhân. Nhân viên gửi > 10 tin/phút **không** bị chặn (TC-11/38 dùng 55 tin) |
| TC-71 | I | Cùng `remoteAddr` tạo hội thoại mới bằng 6 mã vãng lai khác nhau (ngưỡng mặc định 5 / 10 phút; test đọc ngưỡng từ `AppProperties` thay vì cứng số) → thêm 1 mã từ IP khác; mã đã có hội thoại từ IP đó gửi tiếp | Mã 1–5 → 2xx; mã 6 → 429 `RATE_LIMITED`, không tạo dòng; IP khác → 2xx; mã cũ gửi tiếp vẫn 2xx (giới hạn chỉ áp lúc **tạo** hội thoại) |
| TC-72 | U | `VisitorRateLimiter` với `Clock` giả: 5 lần trong cửa sổ → lần 6 từ chối → qua `ipWindowMinutes` → cho lại | Đúng biên cửa sổ; IP khác đếm riêng |
| TC-73 | I | R4 + TL item 2: cùng mã V1 **chưa có hội thoại** gửi 8 tin song song (8 thread + latch) | Tất cả 2xx (bắt `DataIntegrityViolationException` rồi đọc lại); đúng **1** dòng hội thoại cho mã đó; 8 tin; `staff_unread = 8` (cập nhật nguyên tử, không mất lượt cộng); `last_message_preview` = body của tin có `id` lớn nhất |
| TC-74 | I | TL item 2: hội thoại OPEN — khách gửi 5 tin song song với CS1 + CS2 gửi mỗi người 2 tin | Đủ 9 tin; `customer_unread = 4` (tăng đúng số tin nhân viên); `staff_unread` ∈ [0, 5] và bằng số tin khách có `id` lớn hơn tin nhân viên cuối cùng (bất biến từ quy tắc "nhân viên gửi → `staff_unread = 0`") — không âm, không lớn hơn số tin khách |
| TC-75 | I | Ràng buộc DB (SQL trực tiếp, chỉ kiểm schema): chèn hội thoại có cả `patient_user_id` và `visitor_token_hash`; không có cả hai; `status = 'FOO'`; tin `sender_type = 'STAFF'` không `staff_user_id`; tin body `'   '`; hai hội thoại cùng `patient_user_id` | Mỗi lệnh bị Postgres từ chối (CHECK / unique) |
| TC-76 | U | `CustomerIdentity` / hash mã: mã UUID chữ hoa và chữ thường | Ghi nhận cách dev chuẩn hoá: cùng một UUID viết hoa/thường phải ra cùng hash **hoặc** bị coi là mã khác một cách nhất quán (FE `crypto.randomUUID()` luôn chữ thường — ghi kết quả, không phải lỗi nếu nhất quán) |

### 1.10 Hồi quy (spec §4 + design + TL)

| ID | Tầng | Kịch bản | Expected |
|---|---|---|---|
| TC-77 | M | Đăng nhập lần lượt `admin`, `letan`, `bacsi`, `duocsi`, P, CS1 | Mỗi vai trò về đúng trang như trước (ADMIN/RECEPTIONIST vào khu quản trị cũ, bác sĩ/dược sĩ trang của mình, P trang chủ kèm đặt lịch), CS1 → `/admin/support` |
| TC-78 | I | `letan` gọi `GET /api/reception/appointments` (200) và `GET /api/admin/users` (403); `admin` gọi `GET /api/admin/users` (200) | Quyền cũ không đổi sau khi sửa `SecurityConfig` |
| TC-79 | M | `letan` đăng nhập khu quản trị | Menu giữ nguyên như trước (không có "Chat CSKH", không có nút chat nổi) |
| TC-80 | I | Sau khi thêm `dispatcherTypeMatchers(ASYNC, ERROR).permitAll()`: không token gọi một endpoint cần đăng nhập không liên quan (`GET /api/auth/me`, `POST /api/bookings`) | Vẫn 401 (permitAll ASYNC/ERROR không mở lỗ cho REQUEST thường) |
| TC-81 | I | `admin` tạo nhân viên DOCTOR / RECEPTIONIST, sửa thông tin (`PUT /api/admin/users/{id}`) | 201 / 200 như trước, role đúng |
| TC-82 | M | `admin` trang "Nhân viên": tạo, sửa, khoá/mở khoá nhân viên vai trò cũ | Như trước, tag các vai trò cũ không đổi |
| TC-83 | M | Màn hẹp 360×800 (`resize_window`): trang chủ chưa đăng nhập và đã đăng nhập P; ô chat đóng và đang mở; đặt một lịch qua `BookingWidget` | Nút chat không che nút đặt lịch / nút gửi của form; khi ô chat mở vẫn đóng được để thao tác đặt lịch; đặt lịch thành công |
| TC-84 | M | TL item 3: mở `/` chưa đăng nhập với `localStorage` sạch, chỉ xem trang 30 s (`read_network_requests`) → mở bảng chat → đóng bảng → gửi tin; đăng nhập P rồi đăng xuất | Không có request `/api/public/support/stream` khi chỉ xem trang; stream mở khi mở bảng/có hội thoại; đăng xuất → stream đóng (không còn request treo); khách vãng lai đã có hội thoại vào lại trang thì stream mở |
| TC-85 | M | Ô chat khách: gửi `<script>alert(1)</script>` và `<b>đậm</b>`; nhân viên xem | Hiện nguyên văn dạng text, không chạy script, không in đậm; xuống dòng giữ (`pre-wrap`) — R7 |
| TC-86 | I | Gửi body `<script>alert(1)</script>` | Lưu và trả về nguyên văn (không escape/biến đổi phía BE) |
| TC-87 | M | Proxy Vite (R2): ô chat khách + `admin` trao đổi 3 tin qua `:5175` | Tin tới trong vài giây (không bị đệm tới khi đóng kết nối); để ô chat mở > 1 phút không bị cắt (ping 25 s) |
| TC-88 | — | `npm run typecheck` trong `web/` | Không lỗi |

## 2. Bảng ánh xạ AC → tầng test (27/27 AC)

| AC | Tầng | Test case | File::test (dự kiến — chốt theo diff) |
|---|---|---|---|
| AC-01 | I + M | TC-01, TC-02, TC-03 | `SupportChatIntegrationTest::visitorSendsWithoutLogin`, `::visitorTokenRequired` |
| AC-02 | I + M | TC-04, TC-05 | `SupportChatIntegrationTest::patientConversationShowsPatientInfo` |
| AC-03 | S + M | TC-06, TC-07 | `SupportChatStreamIntegrationTest::customerStreamReceivesStaffReply` (hoặc lớp SSE của dev) |
| AC-04 | I + M | TC-08, TC-09 | `SupportChatIntegrationTest::customerUnreadAndRead` |
| AC-05 | I + M | TC-10, TC-11, TC-12 | `SupportChatIntegrationTest::visitorSeesHistoryWithSameToken`, `::customerPaging` |
| AC-06 | I + M | TC-13, TC-14 | `SupportChatIntegrationTest::patientSeesHistoryOnNewLogin` |
| AC-07 | I + M | TC-15, TC-16 | `SupportChatIntegrationTest::loginDoesNotMergeVisitorConversation` |
| AC-08 | I + U + M | TC-17, TC-18, TC-19, TC-20 | `SupportChatIntegrationTest::blankAndTooLongRejected`; `SupportChatServiceTest::trimsBodyAndTruncatesPreview` |
| AC-09 | M | TC-21 | Thủ công (logic gửi lạc quan + gửi lại thuần FE, web chưa có runner test) |
| AC-10 | I + U + M | TC-22, TC-23, TC-56 | `SupportChatIntegrationTest::customerReopensClosedConversation`; `SupportChatServiceTest::reopenResetsAssignee` |
| AC-11 | I + M | TC-24, TC-25 | `SupportChatIntegrationTest::messageSavedWithoutStaffOnline` (lưu tin); dòng nhắc: Thủ công |
| AC-12 | I + M | TC-26, TC-27 | `SupportChatIntegrationTest::nonPatientRolesForbiddenOnCustomerEndpoints` |
| AC-13 | I | TC-28, TC-29, TC-30 | `SupportChatIntegrationTest::visitorCannotReadOthers`, `::customerCannotUseStaffEndpoints`, `::expiredJwtIs401` |
| AC-14 | I + M | TC-32, TC-33 | `SupportChatIntegrationTest::supportRoleOnlyReachesSupportApi` |
| AC-15 | I + M | TC-34, TC-35, TC-36 | `SupportChatIntegrationTest::staffListOrderAndFields`, `::staffListFilters` |
| AC-16 | I + M | TC-37, TC-38, TC-39, TC-40 | `SupportChatIntegrationTest::detailMessagesAndRead`, `::staffPaging`, `::unknownConversation404` |
| AC-17 | I + S | TC-41, TC-42 | `SupportChatIntegrationTest::firstReplyClaims`; `SupportChatStreamIntegrationTest::staffSeesAssigneeLive` |
| AC-18 | I + U | TC-43, TC-44 | `SupportChatIntegrationTest::concurrentFirstRepliesOneAssignee`; `SupportChatServiceTest::lostClaimStillSaves` |
| AC-19 | I + M | TC-45, TC-46, TC-47 | `SupportChatIntegrationTest::otherStaffReplyKeepsAssignee`, `::customerDtoHidesStaff` |
| AC-20 | S + I + M | TC-48, TC-50, TC-51 | `SupportChatStreamIntegrationTest::staffStreamReceivesCustomerMessage`; `SupportChatIntegrationTest::unreadCount` |
| AC-21 | I + M | TC-52, TC-53 | `SupportChatIntegrationTest::readSyncsForWholeTeam`; ô nổi: Thủ công |
| AC-22 | I + S + M | TC-54, TC-55, TC-56 | `SupportChatIntegrationTest::closeKeepsAssigneeLeavesDefaultFilter`; `SupportChatStreamIntegrationTest::closeSendsNothingToCustomer` |
| AC-23 | M (+ U, S) | TC-57, TC-58, TC-59, TC-60 | Nối lại + refetch là logic FE (`sse.ts`) → Thủ công; phía BE: `SupportEventHubTest::dropsBrokenEmitter`, `SupportChatStreamIntegrationTest::noEventOnRollback` |
| AC-24 | I + S | TC-49, TC-61, TC-62 | `SupportChatIntegrationTest::otherRolesForbiddenOnStaffEndpoints`, `::staffEndpointsNeedLogin`; `SupportChatStreamIntegrationTest::doctorStream403` |
| AC-25 | I + M | TC-63, TC-64, TC-65 | `SupportChatIntegrationTest::supportRoleSeeded`, `::adminCreatesSupportStaff` |
| AC-26 | I + M | TC-66, TC-67 | `SupportChatIntegrationTest::adminWorksAsSupport` |
| AC-27 | I + M | TC-68, TC-69 | `SupportChatIntegrationTest::disabledAssigneeStillShownOthersReply` |

Thêm (không AC — design/TL/GĐ): rate limit GĐ-09 TC-70…72; race tạo hội thoại + bộ đếm nguyên tử (TL item 2, R4)
TC-73, TC-74; ràng buộc schema TC-75; hash mã TC-76; JWT hết hạn (TL item 1) TC-30/31; SSE chỉ mở khi cần (TL item 3)
TC-84; ASYNC dispatch (TL item 4, R3) TC-48/49/80; hồi quy TC-77…TC-88.

## 3. Lựa chọn test để chạy (bước 2)

Một lệnh cho mỗi tầng, chạy song song trong cùng lượt (qa-process.md "Tốc độ test"):

- **Unit:** `SupportChatServiceTest, VisitorRateLimiterTest, SupportEventHubTest` (tên theo dev) + `AuthServiceTest`
  (vì thêm `AuthService.briefs`).
- **Integration** (DB `qa_support_chat`, lệnh `(set -a; . ./.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url support_chat)"; cd backend && ./mvnw -q test -Dtest=…)`):
  `SupportChatIntegrationTest, SupportChatStreamIntegrationTest` (hoặc lớp tương ứng của dev) — 2 lớp < 8, một process.
  Hồi quy quyền/tạo nhân viên (TC-78, 80, 81) viết trong lớp support vì không có lớp integration `auth` sẵn.
- Bỏ: `booking/*`, `clinic/*`, `emr/*`, `pharmacy/*`, `patient/*`, `aftercare/*` (module không bị chạm theo design — xác
  nhận lại theo diff; nếu diff chạm `SecurityConfig` theo cách khác ngoài thêm matcher/CORS thì thêm
  `WebBookingIntegrationTest` làm hồi quy endpoint public).
- Web: `npm run typecheck`. Danh sách cuối chốt lại theo diff khi nhận "DUYỆT".

## 4. Chạy thật (bắt buộc — diff đổi FE + endpoint)

Backend dev trên `localhost:5435/medischedule` (kiểm `DB_URL` trong `.env` cả host lẫn tên DB trước khi chạy) + web
`:5175` qua proxy Vite, trình duyệt dựng sẵn. Hai phiên song song: tab 1 khách (vãng lai, rồi P), tab 2 nhân viên
(`admin`, rồi CS1/CS2 tạo ở TC-65). Đi các TC tầng M: TC-03, 05, 07, 09, 12, 14, 16, 20, 21, 25, 27, 31, 33, 36, 40, 46,
51, 52, 56, 57, 58, 65, 67, 69, 77, 79, 82, 83, 84, 85, 87, 88. Ghi đạt/lỗi + ảnh (`scale: 0.5`) vào báo cáo.

Lưu ý thực hiện: tab trong trình duyệt dựng sẵn dùng chung `localStorage` cùng origin → phiên "thiết bị khác" (TC-14) và
"khách vãng lai khác" làm bằng cách xoá key `ms.supportVisitor` / token rồi đăng nhập lại, ghi rõ cách mô phỏng. Mất kết
nối (TC-21, 57, 58) mô phỏng bằng dừng/bật backend (`preview_stop` / `preview_start`). Phần không mô phỏng được ghi rõ
trong báo cáo, không bỏ qua im lặng.

## 5. Rủi ro / điểm cần dev lưu ý (phát hiện khi viết kịch bản — chưa phải bug)

1. **Đếm 2.000 ký tự với emoji (TC-18):** `@Size(max=2000)` đếm UTF-16 code unit, Postgres `VARCHAR(2000)` đếm ký tự,
   `TextArea maxLength` của trình duyệt đếm UTF-16. Ba nơi phải cùng hướng; rủi ro là BE cho qua nhưng DB từ chối → 500.
   Nếu cách đếm BE chặt hơn DB thì không lỗi.
2. **"Người gửi trước được gán" (AC-18):** theo D6, "trước" = commit `claim` trước, không phải `id` tin nhỏ hơn. TC-43
   chỉ khẳng định đúng một người được gán và cả hai tin lưu; không khẳng định assignee = người có tin `id` nhỏ hơn (có thể
   lệch nếu thứ tự insert tin và claim khác nhau giữa hai luồng). Nếu phiên task muốn bất biến chặt hơn thì cần chốt lại.
3. **AC-07 khi FE gửi cả JWT lẫn `X-Visitor-Token`:** TL item 1 nói FE chỉ gửi mã khi **không** có JWT, TC-15 vẫn kiểm BE
   ưu tiên JWT nếu cả hai cùng có (phòng FE gửi thừa).
4. **AC-08 "báo rõ giới hạn":** design dùng `maxLength=2000` + bộ đếm nên khách không thể gõ quá 2.000 trên UI; TC-20 coi
   bộ đếm `2000/2000` là "báo rõ". Lỗi 400 từ BE (TC-18) chỉ lộ khi gọi API trực tiếp.
5. **SSE trong test:** MockMvc không mô phỏng đúng ASYNC dispatch qua filter chain → ca R3 phải chạy cổng thật
   (`RANDOM_PORT`); lớp đó nạp context riêng (thêm một lần khởi động). Nếu chập chờn do thời gian chờ event thì ghi
   `KNOWN_FLAKY.txt` mục [chập chờn] thay vì bỏ.
6. **Rate limiter trong bộ nhớ** sống qua các test cùng context → mỗi test reset bộ đếm và dùng `remoteAddr` riêng (như
   `BookingRateLimiter` ở `WebBookingIntegrationTest`), nếu không TC-71 làm đỏ các test sau.
7. **AC-27:** cần `AuthService.briefs` không lọc `enabled = true`; nếu repo dùng truy vấn có sẵn lọc tài khoản hoạt động
   thì assignee hiện null → TC-68 đỏ.

## 6. Tự chấm cổng kịch bản (qa-process.md, 5 mục)

| # | Mục | Kết quả | Bằng chứng |
|---|---|---|---|
| 1 | Mọi AC có đúng một dòng ánh xạ | ĐẠT | Bảng §2: 27 dòng AC-01…AC-27, không trùng, không thiếu (đếm theo spec §3: 13 phía khách, 11 phía nhân viên, 3 vai trò) |
| 2 | AC có logic backend / race / migration / phân quyền → Integration/Unit | ĐẠT | Phân quyền AC-12/13/14/24 → I (+ S cho stream); race AC-18 → I (TC-43, 10 vòng) + U; bộ đếm nguyên tử, race tạo hội thoại → I (TC-73/74); migration + role AC-25 → I (TC-63/75); mở lại/đóng AC-10/22 → I + U; realtime AC-03/17/20 → S trên cổng thật. Chỉ AC-09 thuần Thủ công (gửi lạc quan + gửi lại là logic FE, không có logic BE riêng); AC-23 phần nối lại là FE → Thủ công, phần BE (gỡ emitter lỗi, không phát event khi rollback) → U + S |
| 3 | AC Thủ công có steps + expected | ĐẠT | Mọi TC tầng M ở §1 có bước (vai trò, trang, thao tác, cách mô phỏng mất mạng/thiết bị khác) + expected cụ thể (text, badge, route, số request stream) |
| 4 | Không còn AC mơ hồ | ĐẠT | Điểm hiểu ngầm đã có quyết định trong spec/design/TL: định danh vãng lai (GĐ-01, D3), không gộp (GĐ-02), dòng nhắc (GĐ-03), tên chung (GĐ-04), 2.000 ký tự (GĐ-05), một hội thoại (GĐ-06), ô nổi chỉ ADMIN (GĐ-07), ngưỡng spam (R6), "gửi trước" = commit trước (D6). Các cách hiểu QA chọn ghi ở §5 (mục 2, 4) để phiên task thấy |
| 5 | Endpoint mới có integration test gọi qua HTTP theo luồng thật | ĐẠT | Cả 4 endpoint khách + 8 endpoint nhân viên qua `MockMvc` với JWT đăng nhập thật / mã vãng lai; 2 endpoint stream qua HTTP cổng thật; hội thoại và tin chỉ tạo bằng API gửi tin của luồng trước, nhân viên CSKH tạo bằng API admin; không `@Transactional` để lộ lazy-load `assignee`/`patient` |

Kết luận tự chấm: đạt 5/5 — chờ phiên task duyệt (mô hình Phiên task: QA không tự duyệt, không đổi phase).

Kịch bản được phiên task duyệt ("DUYỆT", 30/11/2026).

---

# BÁO CÁO TEST (bước 2/2 — qa-run, 30/11/2026)

- **Code được test:** nhánh dev `claude/support-chat-dev-3f39b4` (c365f28, 0fe1c95 V36, fdbf941 sửa CR) merge vào nhánh QA
  `claude/support-chat-qa-751637`. QA chỉ ghi vào thư mục test và `docs/tests/`.
- **Verdict:** **FAILED — 1 lỗi Major ở AC-23.** Test tự động 64/64 xanh; chạy thật đạt mọi ca trừ TC-57/TC-58 (nối lại
  SSE). TC-83 chưa kết luận được (trang chủ ở màn hẹp hiển thị lỗi, CSS trang chủ ngoài diff).

## A. Test tự động

Lệnh (một lần cho cả unit + tích hợp; DB `qa_support_chat` trên `localhost:5435`; worktree không có `.env` nên nạp
`.env` của bản chính):

```
(set -a; . /d/medischedule/.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url support_chat | tail -1)"; cd backend && ./mvnw test -Dtest='SupportChatIntegrationTest,SupportChatStreamIntegrationTest,SupportChatServiceTest,SupportEventHubTest,VisitorRateLimiterTest,SupportCustomerIdentityTest,AuthServiceTest' -Dsurefire.failIfNoSpecifiedTests=false)
```

Output thật (lượt cuối):

```
Tests run: 4,  Failures: 0, Errors: 0 -- AuthServiceTest
Tests run: 16, Failures: 0, Errors: 0 -- SupportChatServiceTest
Tests run: 4,  Failures: 0, Errors: 0 -- SupportEventHubTest
Tests run: 2,  Failures: 0, Errors: 0 -- VisitorRateLimiterTest
Tests run: 27, Failures: 0, Errors: 0 -- SupportChatIntegrationTest      (6 ca dev + 21 ca QA)
Tests run: 7,  Failures: 0, Errors: 0 -- SupportChatStreamIntegrationTest (QA, cổng thật RANDOM_PORT)
Tests run: 4,  Failures: 0, Errors: 0 -- SupportCustomerIdentityTest
Tests run: 64, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS
```

`npm run typecheck` (web): không lỗi (TC-88).

Lần chạy đầu có 4 lỗi, đều do **test QA** đoán sai: detail trả `{conversation, customer}` chứ không phẳng, Page dạng
`VIA_DTO` (`page.totalElements`), và chưa dọn hồ sơ `patient` tự tạo khi đăng ký. Đã sửa test; không phải lỗi sản phẩm.

Test QA viết thêm vào lớp dev `SupportChatIntegrationTest`, cộng một lớp mới `SupportChatStreamIntegrationTest`: dev
chưa có test SSE chạy trên cổng thật, mà ca R3 (ASYNC dispatch) cần cổng thật.

| AC | Test (file::method) |
|---|---|
| AC-01 | `SupportChatIntegrationTest::staffStreamReceivesVisitorMessageAfterCommit` (dev), `::visitorHistoryUnreadAndRead`, `::visitorTokenRequiredOnEveryCustomerEndpoint` |
| AC-02 | `SupportChatIntegrationTest::patientHistoryOnNewLoginAndNoMergeWithVisitor`, `::customerMessageReopensClosedConversation` (dev) |
| AC-03 | `SupportChatStreamIntegrationTest::customerStreamReceivesAnonymousStaffReply` |
| AC-04 | `SupportChatIntegrationTest::visitorHistoryUnreadAndRead` |
| AC-05 | `SupportChatIntegrationTest::visitorHistoryUnreadAndRead`, `::pagingBothSidesAndStaffNotRateLimited` |
| AC-06 | `SupportChatIntegrationTest::patientHistoryOnNewLoginAndNoMergeWithVisitor` |
| AC-07 | `SupportChatIntegrationTest::patientHistoryOnNewLoginAndNoMergeWithVisitor`; `SupportCustomerIdentityTest::patientJwtWinsOverVisitorHeader` (dev) |
| AC-08 | `SupportChatIntegrationTest::blankTooLongAndBoundaryBodies`; `SupportChatServiceTest::blankAndTooLongBodiesAreRejected`, `::previewIsOneLineAndDoesNotSplitSurrogatePair` (dev) |
| AC-09 | Thủ công TC-21 (đạt) |
| AC-10 | `SupportChatIntegrationTest::customerMessageReopensClosedConversation` (dev); `SupportChatServiceTest::customerMessageToClosedConversationReusesItAndGoesThroughReopenUpdate` (dev) |
| AC-11 | `SupportChatIntegrationTest::visitorHistoryUnreadAndRead` (tin được lưu khi không ai trực) + Thủ công TC-25 |
| AC-12 | `SupportChatIntegrationTest::nonPatientRolesForbiddenOnCustomerEndpoints`, `::permissions` (dev) |
| AC-13 | `SupportChatIntegrationTest::visitorCannotSeeAnotherVisitorsConversation` (dev), `::ownershipAndExpiredJwt`, `::staffEndpointsForbiddenForOtherRoles` |
| AC-14 | `SupportChatIntegrationTest::supportRoleScopeAndOldPermissionsUnchanged` |
| AC-15 | `SupportChatIntegrationTest::staffListOrderFieldsAndFilters` |
| AC-16 | `SupportChatIntegrationTest::detailReadUnreadCountAnd404`, `::pagingBothSidesAndStaffNotRateLimited` |
| AC-17 | `SupportChatIntegrationTest::firstReplyClaimsOthersKeepAssignee`; `SupportChatStreamIntegrationTest::staffStreamReceivesCustomerMessageAndAssigneeLive` |
| AC-18 | `SupportChatIntegrationTest::concurrentStaffRepliesClaimOnce` (dev), `::concurrentFirstRepliesRepeated` (10 vòng); `SupportChatServiceTest::secondStaffLosingTheClaimStillSavesMessageAndKeepsAssignee` (dev) |
| AC-19 | `SupportChatIntegrationTest::firstReplyClaimsOthersKeepAssignee` |
| AC-20 | `SupportChatStreamIntegrationTest::staffStreamReceivesCustomerMessageAndAssigneeLive`; `SupportChatIntegrationTest::detailReadUnreadCountAnd404` |
| AC-21 | `SupportChatIntegrationTest::detailReadUnreadCountAnd404` (một người đọc = cả đội đã đọc) + Thủ công TC-52 |
| AC-22 | `SupportChatIntegrationTest::closeKeepsAssigneeAndLeavesDefaultFilter`; `SupportChatStreamIntegrationTest::closeSendsNothingToCustomer` |
| AC-23 | `SupportEventHubTest::*` (dev); `SupportChatStreamIntegrationTest::failedSendPublishesNothing` + Thủ công TC-57/58 (**LỖI**) |
| AC-24 | `SupportChatIntegrationTest::staffEndpointsForbiddenForOtherRoles`, `::permissions` (dev); `SupportChatStreamIntegrationTest::streamAuthorization` |
| AC-25 | `SupportChatIntegrationTest::supportRoleSeededAndManagedByAdmin` |
| AC-26 | `SupportChatIntegrationTest::adminWorksAsSupport` |
| AC-27 | `SupportChatIntegrationTest::disabledAssigneeStillShownOthersCanReply` |
| GĐ-09 / R4 / TL 2 | `::newVisitorConversationsLimitedPerIp`, `::concurrentCustomerMessagesKeepCounterExact` (dev), `::parallelFirstVisitorMessagesCreateOneConversation`, `::mixedConcurrentSendsKeepCountersConsistent` |
| fdbf941 | `SupportChatStreamIntegrationTest::customerStreamsPerIpCappedAndSlotReturnedOnClose` (đủ 6 stream/IP thì stream tiếp theo nhận 429 `RATE_LIMITED`; kênh nhân viên không giới hạn; đóng stream thì trả suất), `::fourthStreamOfSameCustomerClosesOldest` |
| Schema V36 | `SupportChatIntegrationTest::schemaConstraintsRejectInvalidRows` |

Đổi so với kịch bản:
- TC-60 (rollback): thay bằng "request lỗi 400/404 không phát event". Service kiểm 404 trước mọi lệnh ghi, nên qua HTTP
  không tạo được ca commit rồi rollback để quan sát.
- TC-76: dev chuẩn hoá mã về chữ thường trước khi hash
  (`SupportChatServiceTest::visitorTokenHashIsCaseInsensitiveAndNeverTheRawToken`); cách làm nhất quán nên đạt.
- TC-43: dev khẳng định chặt hơn kịch bản (người phụ trách = người gửi tin STAFF có `id` nhỏ nhất). Điều này đúng vì
  service UPDATE khoá dòng hội thoại trước khi chèn tin; 10 vòng lặp của QA đều đạt.

## B. Chạy thật

Môi trường: máy đang chạy backend/web của bản `main` (:8085/:5175) cho phiên khác, nên QA dựng riêng backend nhánh này
ở **:8095 trên DB `qa_support_chat`**. Không áp V36 lên DB dev dùng chung: DB dev đang ở V35, áp V36 trước V33/V34 của
task khác sẽ làm Flyway của task đó lỗi. Web chạy ở :5185 (proxy Vite → :8095). Tài khoản test tạo qua API admin:
`qaadmin`, `qacs1`, `qacs2`, `qadr`, `qarc`, `qaph`, bệnh nhân `qapt@qa.test`. Các tab của trình duyệt dựng sẵn dùng chung
`localStorage`, nên một phía hội thoại đi qua API (curl); bảng ghi rõ phía nào.

| TC | Kết quả | Ghi chú |
|---|---|---|
| TC-84 | Đạt | `localStorage` sạch, chỉ xem trang: không có request `/support/*`; mở bảng chat thì stream mới mở |
| TC-03 | Đạt | Mở ô chat có lời chào, gửi ngay không hỏi gì; Shift+Enter xuống dòng |
| TC-85 | Đạt | `<b>…</b> <script>…</script>` hiện nguyên văn ở cả hai phía; xuống dòng được giữ |
| TC-25 | Đạt | "Nhân viên sẽ trả lời sớm nhất có thể." hiện dưới tin đầu, mất khi có tin nhân viên |
| TC-07 | Đạt | Nhân viên trả lời (API) → tin hiện trong ô chat, không tải lại trang |
| TC-09 | Đạt | Thu nhỏ → badge `2`; mở → badge mất, DB `customer_unread = 0`; F5 không hiện lại |
| TC-12 | Đạt | F5 vẫn còn hội thoại, gửi tiếp được |
| TC-20 | Đạt | Rỗng / chỉ khoảng trắng: nút gửi khoá. Gõ quá 2.000 ký tự: bộ đếm `2197 / 2000` đỏ, nút khoá, báo "Tin nhắn tối đa 2.000 ký tự" |
| TC-21 | Đạt | Tắt backend → "Gửi lỗi: Không kết nối được máy chủ · Gửi lại"; bật lại, bấm Gửi lại → lưu đúng 1 tin |
| TC-58 | **LỖI** | Tắt rồi bật backend: stream khách không nối lại (hơn 45 s không có request `/stream` mới); tin nhân viên chỉ thấy sau F5 |
| TC-16 | Đạt | Chat vãng lai rồi đăng nhập bệnh nhân: không thấy tin vãng lai |
| TC-05 | Đạt | Nhân viên thấy họ tên, SĐT, email của bệnh nhân |
| TC-14 | Đạt | Xoá `localStorage`, đăng nhập lại → thấy hội thoại cũ |
| TC-31 | Đạt | JWT hỏng → về `/login`, token bị xoá, tin không lưu, không rơi về khách vãng lai |
| TC-27 | Đạt | Bác sĩ, dược sĩ, lễ tân: không có nút chat khách |
| TC-79 | Đạt | Lễ tân: menu "Lịch hẹn", "Lễ tân"; không gọi `/api/support` |
| TC-33 | Đạt | CSKH vào thẳng `/admin/support`, menu chỉ có "Chat CSKH"; gõ `/admin/staff`, `/admin/bookings` → về `/admin/support`; không có nút nổi |
| TC-36 | Đạt (có ghi chú) | Danh sách đủ trường, vãng lai hiện "Khách #<id>". Ở viewport 800 px nhãn Segmented bị cắt chữ ("Chư…", "Đan…") — Minor |
| TC-40 | Đạt | Chọn hội thoại → lịch sử + thông tin khách; badge về 0 |
| TC-41, TC-46 | Đạt | Trả lời → "Đang xử lý", "Phụ trách: QA qacs1"; nhân viên thấy tên người gửi, khách thấy "CSKH MediSchedule" |
| TC-51 | Đạt | Khách mới gửi (API) → hội thoại lên đầu, badge menu trong ≤ 3 s (ở trang Chat CSKH và trang Nhân viên) |
| TC-56 | Đạt | Đóng → rời bộ lọc mặc định, giữ người phụ trách; bệnh nhân nhắn lại → "Mới", bỏ người phụ trách, hiện realtime |
| TC-67 | Đạt | ADMIN có menu "Chat CSKH" (kèm badge) và nút nổi ở các trang khác |
| TC-52 | Đạt | Nút nổi ở `/admin/staff` → danh sách rút gọn → chọn → trả lời; ADMIN được gán; badge hết. Ở `/admin/support` nút nổi ẩn; chuyển trang không mở stream thứ hai |
| TC-65 | Đạt | Hộp thoại tạo tài khoản có "CSKH"; danh sách nhân viên có tag "CSKH" |
| TC-69 | Đạt | Khoá CS1 → vẫn hiện "Phụ trách: QA qacs1"; CS2 trả lời được |
| TC-87 | Đạt | Trang nhân viên rảnh ~100 s qua proxy Vite vẫn nhận tin trong < 1 s |
| TC-57 | **LỖI** | Như TC-58 nhưng ở phía nhân viên: tắt/bật backend → sau 80 s vẫn không nối lại; F5 thì thấy tin |
| TC-83 | Chưa kết luận | Ở 360/375 px trang chủ hiện trống (hero `width 0`, `opacity 0`) và nút "Đăng nhập" trên header bị cắt. CSS trang chủ không nằm trong diff (diff `landing` chỉ thêm 4 dòng gắn widget). Ô chat mở ở 375 px nằm gọn (8→367 px, phía trên nút), đóng được. Chưa kiểm được việc đặt lịch khi ô chat đang mở trên màn hẹp |
| TC-82, TC-53 | Không chạy UI | Đã phủ bằng integration (TC-81, TC-53) |

## C. Lỗi tìm thấy

1. **[Major] AC-23 / TC-57, TC-58 — SSE không nối lại khi kết nối treo sau proxy.**
   - Tái hiện: mở ô chat khách hoặc trang "Chat CSKH" qua `:5185` (proxy Vite) → tắt backend → bật lại → gửi tin từ phía
     bên kia. Tin không hiện cho tới khi F5.
   - Chẩn đoán: mở cùng lúc hai `fetch` stream. Stream **trực tiếp** tới backend báo `network error` ngay khi backend tắt
     (client sẽ tự nối lại); stream **qua proxy Vite** vẫn "open" vô thời hạn. `web/src/shared/api/sse.ts` chỉ nối lại
     khi `read()` kết thúc hoặc lỗi, không có watchdog dù server ping mỗi 25 s.
   - Rủi ro ngoài dev: proxy thật (nginx, LB) hoặc mạng chập chờn (kết nối half-open) có thể giữ kết nối treo tương tự.
   - Gợi ý: abort và nối lại khi không nhận byte nào trong ~60 s.
   - Dữ liệu không mất: F5 có đủ tin, badge đúng.
2. **[Minor] TC-36** — nhãn bộ lọc Segmented ("Chưa đóng", "Đang xử lý", "Đã đóng", "Của tôi") bị cắt chữ ở viewport 800 px.
3. **[Ngoài diff, ghi để biết] TC-83** — trang chủ ở màn hẹp 360/375 px hiển thị trống và header bị tràn. Cần kiểm riêng:
   có thể có sẵn trên `main`, hoặc do môi trường giả lập.

Ghi nhận khác (không phải lỗi): `GET /api/public/support/conversation` trả `status: CLOSED` cho khách. Trường này chỉ có
trong JSON, UI không hiện gì, nên AC-22 vẫn đạt.

## D. Dọn dẹp

- Server QA :8095/:5185 đã dừng.
- Đã gỡ junction `web/node_modules` và cấu hình vite tạm, đã khôi phục `.claude/launch.json`.
- DB `qa_support_chat` còn giữ, chờ phiên task chấp nhận báo cáo rồi chạy `qa_db.py drop support_chat`.

---

# BÁO CÁO TEST — VÒNG 2 (sau sửa lỗi, 30/11/2026)

- **Code được test:** nhánh dev `claude/support-chat-dev-3f39b4` @ `c0d5612`, merge vào nhánh QA (merge commit `86861f7`).
  Thay đổi so với vòng 1:
  - merge `origin/main` (5bb6f7e: có V36 `notification_in_app`, V37 `follow_up_reminder_mock`);
  - migration support đổi thành `V38__support_chat.sql`;
  - `web/src/shared/api/sse.ts` thêm watchdog: stream im lặng quá 60 s thì abort rồi nối lại;
  - `support.css` cho nhãn Segmented xuống hàng.
- **Verdict: PASSED.**
  - Test tự động: 64/64.
  - TC-57, TC-58: đạt.
  - TC-36: đạt.
  - TC-83: lỗi có sẵn trên `main`, không do diff.

## A2. Test tự động

DB `qa_support_chat` được drop rồi tạo lại, `DB_URL=jdbc:postgresql://localhost:5435/qa_support_chat`. Lệnh giống vòng 1,
thêm `clean`:

```
(set -a; . /d/medischedule/.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url support_chat | tail -1)"; cd backend && ./mvnw clean test -Dtest='SupportChatIntegrationTest,SupportChatStreamIntegrationTest,SupportChatServiceTest,SupportEventHubTest,VisitorRateLimiterTest,SupportCustomerIdentityTest,AuthServiceTest' -Dsurefire.failIfNoSpecifiedTests=false)
```

```
Tests run: 4,  Failures: 0, Errors: 0 -- AuthServiceTest
Tests run: 16, Failures: 0, Errors: 0 -- SupportChatServiceTest
Tests run: 4,  Failures: 0, Errors: 0 -- SupportEventHubTest
Tests run: 2,  Failures: 0, Errors: 0 -- VisitorRateLimiterTest
Tests run: 27, Failures: 0, Errors: 0 -- SupportChatIntegrationTest   (gồm schemaConstraintsRejectInvalidRows, supportRoleSeededAndManagedByAdmin trên V38)
Tests run: 7,  Failures: 0, Errors: 0 -- SupportChatStreamIntegrationTest
Tests run: 4,  Failures: 0, Errors: 0 -- SupportCustomerIdentityTest
Tests run: 64, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS
```

- `flyway_schema_history` của DB test: `37 follow up reminder mock` → `38 support chat` (success).
- `npm run typecheck`: sạch.
- Lần chạy đầu không có `clean` báo 34 lỗi `Found more than one migration with version 36`. Nguyên nhân: `target/classes`
  của worktree QA còn sót file `V36__support_chat.sql` từ vòng 1 (Maven không xoá resource cũ khi file nguồn đổi tên).
  Đây là lỗi môi trường build cục bộ, không phải lỗi sản phẩm: source chỉ có `V38__support_chat.sql`, và CI build sạch
  sẽ không gặp. Ai đã build nhánh này trước khi đổi tên cần chạy `mvnw clean` một lần.

## B2. Chạy thật (qua proxy Vite :5185 → backend :8095, DB `qa_support_chat`)

| TC | Kết quả | Ghi chú |
|---|---|---|
| TC-58 | **Đạt** | Khách vãng lai mở ô chat, gửi tin → tắt rồi bật backend → 18:13:08 nhân viên trả lời (API) → 18:13:47 tin hiện trong ô chat, không F5 (script theo dõi chạy liên tục, trang không tải lại) |
| TC-57 | **Đạt** | ADMIN mở `/admin/support` → tắt rồi bật backend → 18:14:11 khách mới gửi (API) → 18:14:59 hội thoại "Khách #57" lên danh sách và menu "Chat CSKH" hiện badge `1`, không F5 (khoảng 64 s sau lần nhận byte cuối, khớp watchdog 60 s) |
| TC-36 | **Đạt** | Ở viewport 800×600 đủ 5 nhãn "Chưa đóng", "Mới", "Đang xử lý", "Đã đóng", "Của tôi", không nhãn nào bị cắt (`scrollWidth ≤ clientWidth`) |
| TC-83 | Lỗi có sẵn, ngoài diff | Đã dựng `origin/main` @ `ee7b1b4` (không có code chat, `LandingLayout` không có `CustomerChatWidget`) ở :5186, kiểm ở 375×812. Triệu chứng giống hệt nhánh support: hero `h1` `width 0`, `opacity 0`, nút "Đăng nhập" trên header bị cắt. Kết luận: lỗi responsive trang chủ có sẵn trên `main`, không do diff support-chat. Ô chat ở màn hẹp nằm gọn (vòng 1). Không sửa theo yêu cầu |

## C2. Lỗi còn mở

Không còn lỗi mở trong phạm vi task. Ghi để biết (ngoài phạm vi): trang chủ trên màn hẹp 360/375 px hiển thị trống và
header bị tràn. Lỗi này có sẵn trên `main`, nên mở task riêng nếu cần.

## D2. Dọn dẹp

- Đã dừng server QA :8095/:5185 và bản `main` tạm :5186.
- Đã gỡ worktree tạm `origin/main`, các junction `node_modules` và cấu hình vite tạm; `.claude/launch.json` đã khôi phục.
- Đã chạy `python .claude/scripts/qa_db.py drop support_chat` (đã xoá `qa_support_chat`).
