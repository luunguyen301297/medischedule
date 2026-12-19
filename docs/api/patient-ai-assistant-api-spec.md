# API SPECIFICATION: Trợ lý AI và nhắc chăm sóc Bệnh nhân

**Căn cứ:** BA Spec và Tech Design đã được duyệt nội bộ; không đổi route/contract hiện có ngoài nội dung ghi dưới đây.

## 1. Quy ước chung

- API prefix `/api`; JSON field `camelCase`; nội dung lỗi giữ contract của repo `{code, message, fields}` (không dùng RFC 7807).
- Auth qua `Authorization: Bearer <JWT>` theo `http` client hiện có. AI endpoints vẫn public cho guest; context riêng chỉ có hiệu lực với role `PATIENT`.
- Múi giờ nghiệp vụ `Asia/Ho_Chi_Minh`; timestamps trả ISO-8601 offset.
- Không có API version prefix hiện tại; giữ nguyên route để tương thích các client và `scripts/ai_eval.py`.

## 2. Chat AI — request mở rộng tương thích ngược

### `POST /api/public/ai/chat`

### `POST /api/public/ai/chat/stream`

- **Phân quyền:** Public. Với bệnh nhân, client gửi JWT. Không có token/sai role thì không được đọc context patient.
- **Thay đổi request:** thêm `usePatientContext` optional boolean; thiếu tương đương `false`.
- Các field hiện có giữ nguyên.

#### Request JSON

| Field | Type/format | Required | Validation |
|---|---|---:|---|
| `messages` | array `ChatMessage` | Có | 1..10 phần tử; tin cuối phải `role=user` |
| `messages[].role` | string enum `user`, `assistant` | Có | hiện trạng |
| `messages[].content` | string | Có | không rỗng, tối đa 1000 ký tự |
| `image` | string base64 không có prefix data URI, nullable | Không | giới hạn hiện tại 2,100,000 ký tự; chỉ ảnh ở tin cuối |
| `usePatientContext` | boolean | Không | thiếu = false; chỉ chấp nhận hiệu lực khi JWT role PATIENT; không nhận patient/user id |

Ví dụ cho patient đã đồng ý trong cuộc trò chuyện hiện tại:

```json
{
  "messages": [{"role": "user", "content": "Tôi đang dùng thuốc theo đơn cũ và muốn hỏi nên khám khoa nào"}],
  "usePatientContext": true
}
```

Ví dụ guest hoặc patient không đồng ý: bỏ field hoặc truyền `false`.

#### Response thường `200 application/json`

Giữ nguyên `ChatReply`:

| Field | Type | Required | Ghi chú |
|---|---|---:|---|
| `reply` | string | Có | Nội dung đã dựng từ template/snippet được duyệt; không phải kết luận chẩn đoán |
| `specialty` | string/null | Có | Khoa do logic hiện tại gợi ý; null nếu không có |
| `emergency` | boolean | Có | Xác định theo rule hiện hành |
| `doctors` | array `SuggestedDoctor` | Có | Có thể rỗng |
| `booking` | `BookingDraft`/null | Có | Draft chưa tạo lịch; chỉ endpoint xác nhận booking hiện có tạo lịch sau thao tác người dùng rõ ràng |

#### Response stream `200 text/event-stream`

- `delta`: `{ "text": "..." }` — chỉ chuỗi câu trả lời đã qua bước render an toàn, không stream raw model output.
- `done`: cùng cấu trúc `ChatReply` JSON như trên.
- `error`: `{ "code": "...", "message": "..." }`.
- Lỗi validate/rate limit trước khi mở stream trả JSON lỗi hiện hành (`400`, `429`).

#### Lỗi

| HTTP | `code` | Khi nào |
|---:|---|---|
| 400 | `VALIDATION` / validation code hiện có | Request sai, `messages` không hợp lệ |
| 429 | `RATE_LIMITED` (giữ mã hiện tại thực tế) | Quá giới hạn chat theo IP |
| 503 | mã unavailable hiện có | Ollama/LLM không khả dụng; FE phải cho mở form thủ công |

`usePatientContext=true` không có JWT hoặc không phải PATIENT không được cấp dữ liệu; endpoint guest vẫn hoạt động không có context. Từ chối consent không phải lỗi API.

## 3. Quản lý giờ nhắc thuốc

### `GET /api/patient/medication-reminders`

- **Phân quyền:** `PATIENT`.
- **Response `200`:** danh sách thuốc thuộc profile chính của user, chỉ prescription status `DISPENSED` và còn trong course window.
- Không phân trang trong phiên bản này vì collection bị giới hạn bởi thuốc đang dùng; nếu phát sinh danh sách lớn, thêm paging tương thích sau.

`MedicationReminderItem`:

| Field | Type/format | Nullable | Ghi chú |
|---|---|---:|---|
| `prescriptionItemId` | integer (int64) | Không | ID dùng cho PUT; ownership server-side |
| `appointmentId` | integer (int64) | Không | Lượt khám kê toa |
| `visitDate` | string `date` | Không | Ngày khám |
| `drugName` | string | Không | Tên hiển thị sau đăng nhập |
| `activeIngredient` | string | Có | Chỉ hiển thị, không dùng để chẩn đoán |
| `dosage` | string | Không | Hướng dẫn bác sĩ ghi nguyên văn; không parse thành lịch |
| `days` | integer 1..365 | Không | Thời lượng theo toa |
| `courseEndsOn` | string `date` | Không | `dispensedAt` local date + `days - 1` |
| `reminderTimes` | array string `HH:mm` | Không | Rỗng = chưa cấu hình |
| `enabled` | boolean | Không | True khi có ít nhất một lịch nhắc đang bật |

#### Lỗi GET

- `401 UNAUTHORIZED`: chưa đăng nhập.
- `403 FORBIDDEN`: role khác PATIENT.

### `PUT /api/patient/medication-reminders/{prescriptionItemId}`

- **Phân quyền:** `PATIENT`.
- Cập nhật cấu hình thay thế toàn bộ cho một dòng thuốc thuộc patient hiện tại. ID không thuộc user được trả `404 MEDICATION_NOT_FOUND` để không lộ tồn tại.

#### Request JSON

| Field | Type/format | Required | Validation |
|---|---|---:|---|
| `reminderTimes` | array string `HH:mm` | Có | 0..8 phần tử; unique; giờ local `00:00`..`23:59`; rỗng = tắt và vô hiệu hóa toàn bộ lịch nhắc của item |

Ví dụ: `{ "reminderTimes": ["07:00", "19:30"] }`.

#### Response `200`

`MedicationReminderItem` đã lưu theo cùng schema GET.

#### Lỗi PUT

| HTTP | `code` | Khi nào |
|---:|---|---|
| 400 | `VALIDATION_ERROR` | `HH:mm` không đúng, duplicate, quá 8 giờ |
| 401 | `UNAUTHORIZED` | Chưa đăng nhập |
| 403 | `FORBIDDEN` | Sai role |
| 404 | `MEDICATION_NOT_FOUND` | Item không thuộc user, prescription chưa DISPENSED hoặc course đã hết |

## 4. Thao tác lời nhắc thuốc

### `POST /api/patient/notifications/{notificationId}/medication-action`

- **Phân quyền:** `PATIENT`.
- Notification phải thuộc `me.id()`, `channel=IN_APP`, `type=MEDICATION_REMINDER`, còn trỏ tới attempt hiện hành của occurrence đang `SENT`.

#### Request JSON

| Field | Type | Required | Validation |
|---|---|---:|---|
| `action` | enum `TAKEN`, `SNOOZE` | Có | phân biệt hoa thường như enum server |
| `snoozeMinutes` | integer enum `15`, `60` | Chỉ với `SNOOZE` | `TAKEN` phải bỏ field; snooze thứ hai không cho phép |

#### Response `200`

`{ "notificationId": 123, "occurrenceState": "DONE" }` hoặc `{ "notificationId": 123, "occurrenceState": "SNOOZED", "snoozedUntil": "2026-12-19T10:15:00+07:00" }`.

#### Lỗi

- `400 VALIDATION_ERROR`: action/payload không hợp lệ.
- `401 UNAUTHORIZED`, `403 FORBIDDEN`.
- `404 NOTIFICATION_NOT_FOUND`: notification không thuộc user, không đúng type hoặc không tồn tại (không lộ thông tin).
- `409 REMINDER_ALREADY_HANDLED`: occurrence đã DONE/EXPIRED/SNOOZED, attempt cũ hoặc action đã được xử lý.

## 5. Notifications inbox

`GET /api/patient/notifications`, unread-count và mark-read giữ nguyên contract hiện tại. Thêm enum type `MEDICATION_REMINDER`. Payload reminder mới có `{ "actionRequired": true, "prescriptionItemId": 123, "occurrenceId": 456 }`; sau khi thao tác thành công, backend đổi `actionRequired` thành `false` để client không hiện lại các nút đã dùng. Không đưa liều, chẩn đoán, hoặc nội dung nhạy cảm vào text preview. Link/action dùng notification ID và endpoint ở §4.

## 6. Job nội bộ (không phải HTTP API)

- Follow-up job: mỗi ngày 09:00 `Asia/Ho_Chi_Minh`, offset `3` và `1`; gọi read-model/service hiện có, lock chung theo phone với `AppointmentService.place`, re-check eligibility, insert `FOLLOW_UP` notification với dedupe key `follow-up:{recordId}:{offsetDays}`.
- Medication job: mỗi phút; tìm reminders đang enabled, course active và due; claim occurrence idempotently; gửi notification với dedupe key `medication:{occurrenceId}:{attemptNo}`.
- Không có endpoint gọi job thủ công trong API public; test gọi service trực tiếp trên DB `qa_*`.

## 7. Security, rate limits, compatibility

- Không nhận owner/patient id từ body/query cho resource patient; mọi truy vấn derive từ `AuthUser.id`.
- AI consent không persist. Mỗi cuộc trò chuyện mới consent false; khi revoke FE xóa transcript và bắt đầu chat mới.
- Giữ guest form, endpoint guest booking và API createByPatient hiện có. Không đổi endpoint hủy/đổi lịch/hồ sơ/record/lab.
- Chat rate limit hiện tại giữ nguyên; các endpoint quản lý reminder được bảo vệ bằng role + ownership. Chỉ rate limit hiện hữu áp cho AI; không thêm quota nghiệp vụ mới.
