# TECHNICAL DESIGN: Chat chăm sóc khách hàng (CSKH)

- **BA spec:** `docs/tasks/support-chat-ba-spec.md` (đã duyệt)
- **Target Component/Layer:** Fullstack: backend module mới `vn.medischedule.support`, vai trò mới trong `auth`, web
  feature mới `features/support`, chỉnh `landing`, `admin`, `home`, `auth`.

## 0. Quyết định chính (yêu cầu cốt lõi → đánh đổi → quyết định)

| # | Vấn đề | Phương án xét | Quyết định |
|---|---|---|---|
| D1 | Đẩy tin realtime (AC-03, AC-20, AC-23) | (a) Polling 3–5 s; (b) WebSocket STOMP (thêm `spring-boot-starter-websocket`, thư viện STOMP phía web); (c) **SSE** (`SseEmitter` có sẵn trong spring-web) | **(c) SSE.** Chiều đẩy chỉ server → client; gửi tin vẫn là REST. Không thêm dependency backend, không mở kênh bảo mật thứ hai (STOMP cần xác thực riêng ở CONNECT). Polling gây tải đều ngay cả khi không có ai chat. |
| D2 | Xác thực SSE | `EventSource` không gắn được header `Authorization` → (a) token trên query string (lộ token vào log); (b) **đọc stream bằng `fetch`** | **(b)** Viết `shared/api/sse.ts` đọc `text/event-stream` bằng `fetch` + `ReadableStream`, gắn header như `http.ts`; tự kết nối lại có backoff. Không thêm thư viện web. |
| D3 | Nhận diện khách vãng lai (GĐ-01) | (a) cookie phiên; (b) **mã khách do trình duyệt sinh** (`crypto.randomUUID()`, lưu `localStorage`, gửi header `X-Visitor-Token`) | **(b)** Hệ thống stateless JWT, không có cookie. Mã 122 bit ngẫu nhiên là bí mật sở hữu hội thoại; DB chỉ lưu `sha256` của mã. Không cần endpoint cấp mã, không tạo dòng DB cho tới khi khách gửi tin đầu. |
| D4 | Phân phối sự kiện giữa nhiều instance | (a) Redis pub/sub; (b) **bộ nhớ trong 1 instance** | **(b)** Backend hiện chạy một instance. Tách interface `SupportEventPublisher` để sau này thay bằng Redis pub/sub mà không đổi service. Ghi ở Rủi ro R1. |
| D5 | Đếm chưa đọc phía nhân viên | (a) theo từng nhân viên; (b) **chung cho cả đội** | **(b)** Hàng chung (BA): một nhân viên mở hội thoại là coi như đội đã đọc (AC-16). Một cột đếm trên hội thoại, không cần bảng đọc theo người. |
| D6 | Chống tranh nhận hội thoại (AC-18) | khoá bi quan / **UPDATE có điều kiện** | `UPDATE … SET assignee_id = :me, status = 'OPEN' WHERE id = :id AND assignee_id IS NULL` — người commit trước thắng, người sau vẫn lưu tin. |

## 1. Database Schema Changes

Migration mới `V<n>__support_chat.sql`, `n` = version cao nhất trên `origin/main` + 1 **lúc commit** (hiện `origin/main`
tới V31; task `patient-medical-profile` dự kiến V32, `follow-up-reminder` có thể V33 → kiểm lại trước commit).

```
roles: INSERT (6, 'SUPPORT', 'CSKH') ON CONFLICT DO NOTHING

support_conversations
  id                    BIGINT IDENTITY PK
  patient_user_id       BIGINT NULL  FK users(id)       -- bệnh nhân đã đăng nhập
  visitor_token_hash    VARCHAR(64) NULL                 -- sha256 hex của X-Visitor-Token
  status                VARCHAR(16) NOT NULL DEFAULT 'NEW'  CHECK IN ('NEW','OPEN','CLOSED')
  assignee_id           BIGINT NULL  FK users(id)        -- người trả lời đầu tiên (AC-17)
  staff_unread          INT NOT NULL DEFAULT 0           -- tin khách chưa đội CSKH đọc (D5)
  customer_unread       INT NOT NULL DEFAULT 0           -- tin nhân viên khách chưa đọc (AC-04)
  last_message_at       TIMESTAMPTZ NULL
  last_message_preview  VARCHAR(200) NULL
  created_at, updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
  CHECK ((patient_user_id IS NULL) <> (visitor_token_hash IS NULL))   -- đúng một kiểu chủ
  UNIQUE INDEX ON (patient_user_id) WHERE patient_user_id IS NOT NULL  -- GĐ-06: 1 hội thoại / tài khoản
  UNIQUE INDEX ON (visitor_token_hash) WHERE visitor_token_hash IS NOT NULL
  INDEX ON (last_message_at DESC)
  INDEX ON (status, last_message_at DESC)

support_messages
  id                BIGINT IDENTITY PK                   -- thứ tự hiển thị theo id
  conversation_id   BIGINT NOT NULL FK support_conversations(id)
  sender_type       VARCHAR(10) NOT NULL CHECK IN ('CUSTOMER','STAFF')
  staff_user_id     BIGINT NULL FK users(id)             -- bắt buộc khi STAFF (CHECK)
  body              VARCHAR(2000) NOT NULL CHECK (length(btrim(body)) > 0)
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
  CHECK ((sender_type = 'STAFF') = (staff_user_id IS NOT NULL))
  INDEX ON (conversation_id, id DESC)
```

Không có dữ liệu mẫu (memory "mock data vào Flyway" áp dụng khi cần dữ liệu để test; chat tạo được ngay trên giao diện).
Không đổi bảng sẵn có ngoài một dòng `roles`.

## 2. Backend — module `vn.medischedule.support`

```
support/
  domain/      SupportConversation, SupportMessage, ConversationStatus (enum NEW/OPEN/CLOSED), SenderType
  repository/  SupportConversationRepository (findByPatientUserId, findByVisitorTokenHash, search(status, assigneeId, pageable),
               claim(id, staffId) @Modifying UPDATE có điều kiện, countByStaffUnreadGreaterThan(0)),
               SupportMessageRepository (page theo conversationId + beforeId, countRecentCustomer(convId, since))
  service/     SupportChatService      — nghiệp vụ, @Transactional
               CustomerIdentity        — record (patientUserId | visitorTokenHash), dựng ở controller
               SupportEventHub         — đăng ký SseEmitter, implements SupportEventPublisher
               SupportEvents           — record sự kiện; phát bằng ApplicationEventPublisher, hub nghe
                                         @TransactionalEventListener(AFTER_COMMIT) để không đẩy tin chưa commit
               VisitorRateLimiter      — bộ đếm trong bộ nhớ theo IP cho việc tạo hội thoại vãng lai mới
  web/         SupportCustomerController (/api/public/support), SupportStaffController (/api/support)
  dto/         SupportDtos (record)
```

Thông tin bệnh nhân / tên nhân viên lấy qua `AuthService` (thêm `Map<Long, UserBrief> briefs(Collection<Long> ids)`), không
gọi `UserRepository` từ module support.

### 2.1 Vai trò SUPPORT (module `auth`)

- `RoleCode.SUPPORT = "SUPPORT"`; sửa chú thích id cố định trong `Role`.
- `createUser` / `changeRole` nhận sẵn mọi mã vai trò qua `role(code)` → không đổi logic. `PatientService.onUserCreated`
  chỉ xử lý PATIENT → dev xác nhận lại không cần đổi.

### 2.2 Processing Flow

**Khách gửi tin** `POST /api/public/support/messages {body}`

1. Controller dựng `CustomerIdentity`: có JWT với role PATIENT → `patientUserId = me.id()`; có JWT role khác → 403
   `SUPPORT_CUSTOMER_ONLY` (AC-12); không JWT → bắt buộc header `X-Visitor-Token` đúng dạng UUID, nếu thiếu/sai → 400
   `VISITOR_TOKEN_REQUIRED`; hash sha256.
2. Service: tìm hội thoại theo chủ; chưa có → (vãng lai: `VisitorRateLimiter.allowNew(ip)`, vượt → 429
   `RATE_LIMITED`) tạo mới `NEW`. Bắt `DataIntegrityViolationException` do unique index khi hai request đầu chạy song
   song → đọc lại hội thoại vừa được tạo.
3. Giới hạn gửi: > 10 tin khách / 60 giây / hội thoại → 429 `RATE_LIMITED` (GĐ-09; áp cho cả bệnh nhân).
4. `body` trim; rỗng → 400; > 2000 → 400 (`@Size` + `@NotBlank`, AC-08).
5. Hội thoại `CLOSED` → `status = NEW`, `assignee_id = NULL` (AC-10).
6. Lưu message; `staff_unread += 1`, cập nhật `last_message_at/preview` (preview cắt 200 ký tự).
7. Sau commit: phát `MessageCreated` tới kênh khách của hội thoại và kênh nhân viên; phát `ConversationUpdated` (tóm tắt
   + `unreadConversations` tổng) tới kênh nhân viên (AC-20).

**Nhân viên gửi tin** `POST /api/support/conversations/{id}/messages {body}`

1. Lưu message `STAFF` với `staff_user_id = me.id()`.
2. Nếu `assignee_id IS NULL` → `claim(id, me)` (D6). Nhân viên trả lời hội thoại đang `CLOSED` thì chuyển `OPEN` (nhắn
   tiếp là đang xử lý); người phụ trách giữ nguyên nếu đã có.
3. `customer_unread += 1`, `staff_unread = 0` (người trả lời hiển nhiên đã đọc), cập nhật last message.
4. Sau commit: `MessageCreated` tới kênh khách (DTO phía khách: không có tên/id nhân viên, nhãn "CSKH MediSchedule" do FE
   hiển thị — GĐ-04) và kênh nhân viên (có `staffName`); `ConversationUpdated` tới kênh nhân viên.

**Đọc / đóng**: `read` đặt `staff_unread = 0` (nhân viên) hoặc `customer_unread = 0` (khách) rồi phát
`ConversationUpdated`; `close` đặt `CLOSED`, không đổi người phụ trách, không phát gì tới khách (AC-22).

**SSE** (`SupportEventHub`)

- `GET /api/public/support/stream` (khách, theo `CustomerIdentity`; chưa có hội thoại vẫn đăng ký theo khoá chủ để nhận
  tin của hội thoại sẽ tạo) và `GET /api/support/stream` (nhân viên, kênh chung).
- `SseEmitter(30 phút)`; mỗi 25 giây gửi comment `: ping` (`@Scheduled`; repo **chưa** bật scheduling → thêm
  `@EnableScheduling` vào một `@Configuration` trong module support) để
  proxy không cắt; header `Cache-Control: no-cache`, `X-Accel-Buffering: no`.
- Gửi lỗi (`IOException`) → bỏ emitter khỏi registry. Registry `ConcurrentHashMap<key, CopyOnWriteArraySet<SseEmitter>>`.
- Tên event: `message`, `conversation`. Không dùng `Last-Event-ID`: client **mỗi lần kết nối (lại) đều tải lại** danh
  sách/tin mới nhất qua REST (AC-23, AC-09 phía nhận).
- Security: request SSE đi qua `JwtAuthFilter` như mọi request; endpoint khách nằm dưới `/api/public/**` (permitAll),
  endpoint nhân viên dưới `/api/support/**` (authenticated + `@PreAuthorize`). Spring Security 6 áp lại kiểm quyền cho
  dispatch ASYNC → cần `.dispatcherTypeMatchers(ASYNC, ERROR).permitAll()` (hoặc tương đương) để SseEmitter không bị 401
  khi hoàn tất; dev kiểm bằng test.

## 3. API Contract Overview

Khách — `/api/public/support` (JWT PATIENT **hoặc** header `X-Visitor-Token`):

| Method | Path | Mô tả | AC |
|---|---|---|---|
| GET | `/conversation?before={msgId}&size=50` | `{conversation: {id, status, customerUnread} \| null, messages: CustomerMessage[], hasMore}`; tin cũ → mới | AC-05, AC-06 |
| POST | `/messages` `{body}` | → `CustomerMessage` | AC-01, 02, 08, 10, 11 |
| POST | `/read` | `customer_unread = 0` → 204 | AC-04 |
| GET | `/stream` | SSE | AC-03 |

`CustomerMessage = {id, sender: 'CUSTOMER'|'STAFF', body, createdAt}`.

Nhân viên — `/api/support` (`@PreAuthorize("hasAnyRole('ADMIN','SUPPORT')")`, AC-24):

| Method | Path | Mô tả | AC |
|---|---|---|---|
| GET | `/conversations?status=NEW\|OPEN\|CLOSED&mine=bool&page&size` | Page `ConversationSummary` sắp `last_message_at DESC NULLS LAST`. Không truyền `status` = NEW + OPEN | AC-15 |
| GET | `/conversations/{id}` | `ConversationDetail = summary + customer {kind: PATIENT\|VISITOR, fullName?, phone?, email?}` | AC-16 |
| GET | `/conversations/{id}/messages?before&size=50` | `StaffMessage[]` + `hasMore` | AC-16 |
| POST | `/conversations/{id}/messages` `{body}` | → `StaffMessage` | AC-17, 18, 19 |
| POST | `/conversations/{id}/read` | 204 | AC-16, 21 |
| POST | `/conversations/{id}/close` | → summary | AC-22 |
| GET | `/unread-count` | `{conversations: number}` (số hội thoại có `staff_unread > 0`) | AC-20 |
| GET | `/stream` | SSE | AC-20, 23 |

`ConversationSummary = {id, customerName, customerKind, status, assignee: {id, fullName} | null, lastMessageAt,
lastMessagePreview, staffUnread}`. Tên khách vãng lai: `"Khách #" + id` (FE hiển thị, BE trả `customerName = null`).
`StaffMessage = CustomerMessage + {staffId, staffName}`.

Mã lỗi mới: `SUPPORT_CUSTOMER_ONLY` (403), `VISITOR_TOKEN_REQUIRED` (400), `RATE_LIMITED` (429),
`SUPPORT_CONVERSATION_NOT_FOUND` (404). `GlobalExceptionHandler` đã xử lý `ApiException` với status tuỳ ý.

CORS: thêm `X-Visitor-Token` vào `allowedHeaders` trong `SecurityConfig` (dev đi qua proxy Vite nên cùng origin, nhưng môi
trường thật có thể khác origin).

## 4. Permission Model

| Ai | Được làm |
|---|---|
| Khách vãng lai (có mã trình duyệt) | Đọc/gửi/đánh dấu đọc **chỉ** hội thoại có `visitor_token_hash = sha256(mã)` (AC-13) |
| PATIENT | Như trên với hội thoại `patient_user_id = me.id` (AC-13); không truy cập được hội thoại vãng lai cũ (GĐ-02) |
| DOCTOR, PHARMACIST, RECEPTIONIST | Không dùng endpoint khách (403) và không dùng endpoint nhân viên (403) — AC-12, AC-24 |
| SUPPORT, ADMIN | Toàn bộ `/api/support/**`; không có ownership — hàng chung (AC-19) |

Endpoint khách **không nhận id hội thoại từ client** → không có IDOR; chủ hội thoại suy ra từ JWT hoặc mã trình duyệt.

## 5. Frontend

**Dùng chung**
- `shared/api/sse.ts`: `openEventStream(url, {headers, onEvent, onOpen})` → hàm đóng. Đọc `fetch` stream, tách theo
  `\n\n`, parse `event:`/`data:`, bỏ comment; kết nối lại khi rớt (1 s → 2 s → … tối đa 30 s), gọi `onOpen` mỗi lần mở
  lại để caller refetch. Header JWT lấy từ `tokenStore` như `http.ts`; 401 thì dừng.

**`features/support/`** (feature mới; export qua `index.ts`)
- `api.ts`: `customerSupportApi`, `staffSupportApi` (axios `http`; header `X-Visitor-Token` khi không có JWT).
- `visitor.ts`: lấy/tạo mã trong `localStorage` (`ms.supportVisitor`).
- `CustomerChatWidget.tsx`: nút tròn góc phải dưới + `Badge` chưa đọc; bảng chat (lời chào, danh sách tin, ô nhập
  `TextArea` `maxLength=2000` có đếm ký tự, Enter gửi / Shift+Enter xuống dòng). Gửi lạc quan: tin hiện trạng thái
  "đang gửi", lỗi → "Gửi lỗi · Gửi lại" (AC-09). Dòng nhắc AC-11 khi chưa có tin STAFF nào. Tin STAFF hiện tên "CSKH
  MediSchedule". Mở bảng → gọi `/read`. Không render khi đã đăng nhập mà role khác PATIENT (đọc `['me']` query).
- `admin/SupportPage.tsx` (route `/admin/support`): hai cột — danh sách (Segmented lọc Mới / Đang xử lý / Đã đóng / Của
  tôi, mỗi dòng: tên, preview, giờ, Badge, người phụ trách) và khung chat (thông tin khách, tin kèm tên nhân viên, nút
  "Đóng hội thoại").
- `admin/StaffChatWidget.tsx`: nút nổi trong `AdminLayout` (ẩn khi đang ở `/admin/support` và với role SUPPORT — GĐ-07),
  mở `Drawer`/panel nhỏ: danh sách rút gọn → chọn → khung chat dùng chung component với `SupportPage`.
- `admin/useSupportStream.ts`: một kết nối SSE nhân viên cho cả `AdminLayout` (đặt ở layout, cung cấp qua context), cập
  nhật cache React Query (`['support','conversations',…]`, `['support','messages',id]`, `['support','unread']`) — tránh
  hai kết nối khi trang và ô nổi cùng mở.
- `support.css` dùng `var(--ms-*)`, không box-shadow (viền `--ms-border`), không mã màu cứng.

**Chỉnh chỗ có sẵn**
- `features/auth`: `Role` thêm `'SUPPORT'`, `ROLE_LABEL.SUPPORT = 'CSKH'`.
- `features/admin/staff`: `STAFF_ROLES` thêm SUPPORT; màu tag trong `StaffPage`.
- `features/admin/layout/AdminLayout`: cho SUPPORT vào, chỉ trang `/admin/support`; thêm mục menu "Chat CSKH" (icon
  `MessageOutlined`, Badge số hội thoại chưa đọc) cho ADMIN và SUPPORT; mount `StaffChatWidget` + provider SSE.
  RECEPTIONIST giữ nguyên menu.
- `features/admin/AdminRoutes`: route `support` (lazy import từ `@/features/support`).
- `features/home/HomePage`: SUPPORT → `<Navigate to="/admin/support">` (AC-14).
- `features/landing/LandingLayout`: render `<CustomerChatWidget />` (khách vãng lai ở `LoginPage` và bệnh nhân ở
  `HomePage`). Kiểm trên màn hình hẹp: nút chat không che nút đặt lịch.

## 6. Risks & Edge Cases

| # | Rủi ro / biên | Xử lý |
|---|---|---|
| R1 | Nhiều instance backend → SSE ở instance khác không nhận sự kiện | Hiện 1 instance. `SupportEventPublisher` là interface; khi scale thì thêm bản Redis pub/sub (Redis đã có trong stack). Client vẫn refetch khi kết nối lại nên không mất dữ liệu, chỉ chậm. |
| R2 | Proxy (Vite / nginx) đệm SSE | Header `X-Accel-Buffering: no`, ping 25 s; QA kiểm qua proxy Vite. |
| R3 | Spring Security chặn ASYNC dispatch của SseEmitter → 401/AccessDenied lúc đóng stream | Cho phép `DispatcherType.ASYNC/ERROR` trong `SecurityConfig`; test tích hợp mở stream. |
| R4 | Hai request đầu tiên của cùng khách tạo hai hội thoại | Unique partial index + bắt lỗi trùng rồi đọc lại (2.2 bước 2). |
| R5 | Hai nhân viên cùng trả lời (AC-18) | UPDATE có điều kiện (D6). |
| R6 | Spam vãng lai đổi mã liên tục | `VisitorRateLimiter` theo IP cho việc **tạo hội thoại mới** (mặc định 5 / 10 phút; thêm record `Support(int newConversationsPerIp, int ipWindowMinutes, int messagesPerMinute)` vào `AppProperties` + `application.yml` `${…:default}` + `.env.example`) + giới hạn 10 tin/phút/hội thoại. Bộ nhớ trong, mất khi khởi động lại — chấp nhận. IP lấy từ `request.getRemoteAddr()` (chưa có reverse proxy). |
| R7 | XSS qua nội dung tin | React render text (không `dangerouslySetInnerHTML`); CSS `white-space: pre-wrap`. |
| R8 | Lộ mã khách vãng lai | Chỉ lưu hash; mã nằm `localStorage` như JWT hiện tại. |
| R9 | Nhân viên bị khoá vẫn là người phụ trách (AC-27) | Chỉ hiển thị tên; không ràng buộc nào chặn người khác trả lời. |
| R10 | Kết nối SSE treo khi tab ẩn lâu / mất mạng (AC-23) | Client tự nối lại + refetch khi `onOpen`. |
| R11 | Số thứ tự migration đụng task song song | Đặt số lúc commit (mục 1). |

## 7. Ánh xạ AC → thiết kế

| AC | Ở đâu |
|---|---|
| AC-01, 05, 13 | D3, endpoint khách, Permission |
| AC-02, 06, 07 | `CustomerIdentity` theo JWT PATIENT; GĐ-02 không gộp |
| AC-03, 04, 20, 23 | SSE (D1, D2), `customer_unread` / `staff_unread`, refetch khi nối lại |
| AC-08, 09, 11 | Validation `@NotBlank @Size(2000)`; gửi lạc quan + gửi lại; dòng nhắc FE |
| AC-10, 22 | Mở lại khi khách nhắn vào hội thoại CLOSED; `close` |
| AC-12, 24 | 403 cho vai trò khác; widget không render |
| AC-14, 25, 26 | Vai trò SUPPORT, `HomePage`, `AdminLayout`, `STAFF_ROLES` |
| AC-15, 16, 21 | `/conversations`, `/conversations/{id}`, `StaffChatWidget` dùng chung cache |
| AC-17, 18, 19 | `claim` có điều kiện (D6), `StaffMessage.staffName`, DTO khách ẩn tên |
| AC-27 | R9 |

## 8. Test gợi ý cho QA

- Backend tích hợp (DB `qa_*`): quyền theo từng vai trò cho cả hai nhóm endpoint; vãng lai A không đọc được hội thoại
  của B; tranh nhận (hai luồng song song); mở lại hội thoại CLOSED; giới hạn 2000 ký tự và 429; mở SSE nhận được sự kiện
  sau khi gửi tin.
- Web: e2e hai trình duyệt (khách vãng lai + ADMIN) gửi qua lại thấy tin không tải lại trang; badge; mất mạng → gửi lại.
- Hồi quy: đăng nhập và chuyển hướng ADMIN / RECEPTIONIST / PATIENT; tạo nhân viên; trang chủ đặt lịch trên màn hẹp.
