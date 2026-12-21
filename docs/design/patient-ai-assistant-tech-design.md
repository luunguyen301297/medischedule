# TECHNICAL DESIGN: Hoàn thiện trải nghiệm Bệnh nhân — Trợ lý AI, đặt lịch và nhắc chăm sóc

- **Spec:** `docs/tasks/patient-ai-assistant-ba-spec.md` (đã được người dùng duyệt)
- **Target Component/Layer:** Fullstack — web khu bệnh nhân/support; backend `ai`, `emr`, `patient`, `pharmacy`, `notification`; PostgreSQL/Flyway.
- **Database Schema Changes:** Có. Migration mới cho khóa chống gửi trùng và lịch nhắc theo từng thuốc/kỳ nhắc.
- **API Contract Overview:** Bổ sung cờ đồng ý ngữ cảnh cho chat; API quản lý lịch nhắc thuốc và thao tác lời nhắc. Luồng tái khám tự động không cần API mới.

## 1. Yêu cầu cốt lõi → đánh đổi → quyết định

| Yêu cầu | Đánh đổi | Quyết định |
|---|---|---|
| Bệnh nhân đặt lịch AI là chính nhưng có đường dự phòng | Bỏ hẳn form làm mất khả năng đặt khi AI/LLM không khả dụng | Giữ `PatientLayout` booking dialog hiện có; thêm CTA dự phòng rõ trong Trợ lý y tế và khi chat lỗi. Form khách công khai không đổi. |
| AI tham khảo bệnh án khi được đồng ý | Gửi toàn bộ EMR tăng rủi ro riêng tư và prompt quá dài; không dùng EMR thì thiếu cá nhân hóa | Client chỉ gửi cờ đồng ý; server lấy dữ liệu theo `AuthUser.id`, không nhận `patientId` từ client. Cùng cờ consent gate toàn bộ dữ liệu riêng theo bệnh nhân, gồm cả bác sĩ từng khám. Context chỉ ở request hiện tại. |
| AI chỉ tư vấn an toàn, không chẩn đoán | Prompt đơn thuần không bảo đảm model luôn tuân thủ | Backend quyết định intent/triage/specialty/emergency/booking bằng dữ liệu đã duyệt và logic code; nội dung y khoa được dựng từ template/snippet đã duyệt. LLM chỉ chọn intent/slot và hỏi làm rõ trong contract; không trả prose y khoa tự do. Nếu output không hợp lệ thì trả fallback cố định. |
| Nhắc tái khám và thuốc tự động, không gửi trùng | Scheduler có thể chạy lặp hoặc nhiều instance; dữ liệu thông báo hiện chưa có khóa idempotency | Dùng `notification.dedupe_key` và unique index cho gửi tự động; vẫn giữ thông báo tái khám thủ công `FOLLOW_UP` hiện có. |
| Bệnh nhân đặt giờ riêng theo từng thuốc khi không có giờ được kê cấu trúc | Trường `dosage` hiện là chữ tự do; tự phân tích thành giờ có thể nhầm hướng dẫn | Tạo cấu hình giờ nhắc riêng theo `prescription_item`; không parse `dosage`. Không sửa giao diện kê đơn bác sĩ trong task này. |

## 2. Kiến trúc và ranh giới module

- **`ai`:** `AiChatController` nhận `ChatRequest` và `AuthUser` tùy chọn như hiện tại; `AiChatService.prepare` chỉ yêu cầu context bệnh án khi cờ đồng ý bật và `AuthUser.role == PATIENT`.
- **`emr`:** thêm service method trả về một DTO context y tế có giới hạn cho người dùng hiện tại. Method dùng `PatientService.ownedBy(userId)` làm nguồn hồ sơ; lấy dị ứng, bệnh nền/chẩn đoán gần đây, thuốc đang dùng và tóm tắt xét nghiệm liên quan. Không trả link/file kết quả hoặc dữ liệu hồ sơ người khác. Dữ liệu cá nhân bệnh nhân chỉ được tải khi cùng request có consent bật.
- **`pharmacy`:** sở hữu lịch nhắc gắn với `prescription_item`, vì module này sở hữu đơn và dòng thuốc; kiểm tra đơn đã ký/cấp phát, thời hạn dùng và bệnh nhân sở hữu thông qua service boundary (`PatientService`/service của module sở hữu), không gọi repository module khác.
- **`emr`:** tiếp tục sở hữu danh sách tái khám và điều kiện đủ hiện có trong `FollowUpQueryRepository`; thêm bước quét lịch đến hạn và gửi qua `NotificationService`.
- **`notification`:** tiếp tục sở hữu inbox và gửi IN_APP. Bổ sung loại `MEDICATION_REMINDER`, cơ chế gửi một lần theo `dedupe_key`; quyền đọc/thao tác vẫn buộc theo tài khoản hiện đăng nhập.
- **Web:** mở rộng `AiAssistant`/`useAiChat` cho đồng ý dùng context và đường dự phòng; thêm panel quản lý nhắc thuốc trong `MedicalProfilePage` dựa trên API trả `prescriptionItemId` (không nhét vào `RecordSummaryTabs`, vì `SummaryMedication` hiện không có item id); `NotificationBell` hỗ trợ thao tác lời nhắc thuốc. Không thay đổi trang quản trị hoặc form đặt lịch công khai.

Không tạo `ai-service` FastAPI riêng và không fine-tune model trong task này. AI tiếp tục dùng Ollama local và các hướng dẫn hiện có; “context bệnh án” chỉ sống trong request xử lý chat.

## 3. Database Schema Changes

Migration version phải được chọn sau khi fetch `origin/main` ngay trước khi viết migration, vì checkout hiện có tới V48 và số mới có thể thay đổi.

### 3.1 `notification`

- Thêm `dedupe_key VARCHAR(180) NULL`.
- Tạo unique partial index trên `dedupe_key` khi khác NULL. Thông báo thủ công hiện có để NULL nên không đổi hành vi; job tự động dùng khóa xác định theo mốc/lần nhắc.
- Mở rộng check constraint `ck_notification_type` để nhận `MEDICATION_REMINDER`; cập nhật `Notification.Type` tương ứng.
- Tái sử dụng `FOLLOW_UP` cho thông báo tái khám tự động để chuông và nút đặt lịch hiện có dùng lại được.
- Key đề xuất: `follow-up:{recordId}:{offsetDays}`; thuốc: `medication:{reminderId}:{scheduledAt}`. Không đưa tên thuốc/chẩn đoán vào key.

### 3.2 `medication_reminder`

Một dòng cho mỗi giờ nhắc của một thuốc trong một đơn:

- `id`, `prescription_item_id`, `reminder_time TIME`, `enabled`, `created_at`, `updated_at`.
- Foreign key tới `prescription_item`; unique `(prescription_item_id, reminder_time)`. Không lưu lặp `patient_id`; ownership suy ra qua `prescription_item -> prescription.appointment_id -> appointment.patient_id -> patient.owner_user_id`.
- Chỉ cho cấu hình đơn `DISPENSED` và còn trong đợt dùng; ngày kết thúc tính theo ngày cấp phát (`dispensed_at` theo giờ Việt Nam) + `days - 1`. Đơn `SIGNED` chưa cấp phát chưa được nhắc uống. Patient có thể tự tắt.
- Giờ lấy từ nguồn bác sĩ chỉ khi có dữ liệu thời gian cấu trúc gắn với đúng thuốc; ở schema hiện tại chưa có trường đó. Vì BA đã chốt không sửa màn bác sĩ, bệnh nhân tự cấu hình giờ cho từng thuốc; không diễn giải `dosage` dạng chữ.

### 3.3 Occurrence và delivery attempt của lời nhắc thuốc

`medication_reminder_occurrence` lưu một lần nhắc theo lịch; `medication_reminder_attempt` lưu từng lần notification (ban đầu hoặc snooze). Đây là state vận hành, không phải báo cáo tuân thủ điều trị cho bác sĩ:

- Mỗi occurrence có `id`, `medication_reminder_id`, `scheduled_at TIMESTAMPTZ`, `state` (`PENDING`, `SENT`, `DONE`, `SNOOZED`, `EXPIRED`), `snoozed_until`, `created_at`, `handled_at`.
- Unique `(medication_reminder_id, scheduled_at)`; occurrence được tạo nguyên tử khi scheduler claim lần nhắc.
- Bảng attempt có `id`, `occurrence_id`, `attempt_no`, `notification_id`, `sent_at`; unique `(occurrence_id, attempt_no)`. Dedupe key notification = `medication:{occurrenceId}:{attemptNo}`.
- Callback action tham chiếu occurrence; chuyển trạng thái bằng cập nhật có điều kiện `state = SENT` và kiểm tra attempt hiện hành, nên retry/bấm đúp không tăng snooze nhiều lần. Snooze tối đa một lần cho mỗi occurrence; chọn nhắc lại lần nữa thì trả conflict/đã xử lý.
- Không cung cấp API/report adherence; state chỉ điều khiển occurrence.

### 3.4 Đồng ý sử dụng hồ sơ AI

Không lưu consent hoặc hội thoại vào DB trong task này. Cờ đồng ý theo từng cuộc chat được gửi trong request; server chỉ dùng trong lượt đó. Mỗi cuộc chat mới mặc định tắt và phải hỏi lại.

## 4. Processing Flow / Sequence

### 4.1 Chat AI và context bệnh nhân

1. Bệnh nhân mở `/me/assistant`; trạng thái đồng ý context mặc định tắt. Chat gửi token hiện có như hiện nay. Toàn bộ dữ liệu riêng theo bệnh nhân, gồm `pastDoctorsOf`, chỉ được nạp khi consent bật; behavior PATIENT khác (ví dụ hiển thị booking choices) không cần thêm EMR context.
2. Nếu bệnh nhân bật dùng hồ sơ, giao diện giải thích nhóm dữ liệu được dùng và yêu cầu xác nhận. Khi rút lại, UI xóa transcript và khởi tạo chat mới trước khi gửi tiếp để dữ liệu đã được model nhắc lại trong câu trả lời cũ không còn trong lịch sử request.
3. `AiChatController` nhận request, `AuthUser` optional và chuyển sang `AiChatService`. Nếu cờ bật nhưng không có `PATIENT` thì bỏ qua context cá nhân.
4. `AiChatService` gọi `EmrService` qua service boundary với user id từ JWT. `EmrService` tự xác minh hồ sơ sở hữu, lấy dữ liệu đã giới hạn và trả DTO tóm tắt; không nhận patient id từ client. Dữ liệu lịch sử bác sĩ hiện đã được đưa vào prompt phải dùng cùng consent gate, không được giữ đường cũ để lách consent.
5. Context chỉ được nối vào prompt của request; không ghi log nội dung bệnh án. Guest, tài khoản role khác và patient không đồng ý không có context này.
6. Backend dựng `clinical response facts`/snippet id từ symptom/image guide đã duyệt và rule-based emergency/specialty mapping. LLM trả cấu trúc intent + slot + lựa chọn snippet id + câu hỏi làm rõ từ bộ câu hỏi duyệt; backend kiểm tra mọi id trong allowlist rồi dựng prose từ template. Các trường có hệ quả (`emergency`, `specialty`, doctor options, booking draft) tiếp tục do backend tính, không lấy từ prose model. Schema sai, snippet ngoài allowlist hoặc model lỗi thì fallback template an toàn. Không dùng model làm người kiểm duyệt đầu ra của chính nó.
7. Nếu có booking draft, FE hiện thẻ xác nhận hiện có. Chỉ khi bệnh nhân bấm xác nhận mới gọi endpoint đặt lịch bệnh nhân đã có; mọi rule availability/rate limit vẫn do `AppointmentService` kiểm tra. Không thay API booking và không bỏ form thủ công.

### 4.2 Nhắc tái khám

- Job chạy hằng ngày lúc 09:00 `Asia/Ho_Chi_Minh`, quét ngày tái khám `today + 3` và `today + 1`.
- Dùng điều kiện hồ sơ/bệnh án gần nhất và chưa đặt lịch từ read-model hiện có; trước mỗi lần gửi kiểm tra lại lịch chưa hủy mới hơn. Chỉ người có tài khoản nhận IN_APP.
- Đồng bộ với đặt lịch: reminder job lấy SĐT hồ sơ từ read-model, gọi qua `AppointmentService` để acquire advisory transaction lock hiện có trên SĐT (cùng lock mà `AppointmentService.place` dùng). Khi còn giữ lock, đọc lại eligibility và insert notification; transaction xong mới nhả lock. Không tự tạo lock khác phía `emr`. Nếu SĐT thay đổi đồng thời thì job bỏ qua và lần quét kế tiếp xử lý theo SĐT mới.
- Gửi qua `NotificationService.sendInAppOnce` bằng insert nguyên tử `ON CONFLICT (dedupe_key) DO NOTHING`, trả trạng thái created/already-existing thay vì để unique violation làm hỏng cả batch/job. Mỗi reminder có transaction/đơn vị lỗi cô lập để một lỗi không chặn các bệnh nhân khác.
- Nội dung trung tính: nhắc ngày tái khám và nút mở luồng đặt lịch; không đưa chẩn đoán vào nội dung thông báo.
- Giữ endpoint gửi nhắc thủ công của lễ tân/admin; thông báo thủ công không dùng dedupe key tự động.

### 4.3 Nhắc uống thuốc

1. `GET /api/patient/medication-reminders` chỉ trả thuốc hợp lệ của hồ sơ thuộc JWT hiện tại, `prescriptionItemId`, liều bác sĩ ghi để tham khảo, thời gian dùng và cấu hình nhắc của bệnh nhân.
2. Bệnh nhân bật nhắc và đặt từng giờ theo toa. `PUT` thay toàn bộ giờ của dòng thuốc; tắt nhắc sẽ vô hiệu hóa mọi giờ đang lưu.
3. Job kiểm tra occurrence đến hạn mỗi phút theo giờ phòng khám; atomically claim occurrence bằng unique constraint, tạo attempt 1 và notification trong cùng transaction. Dùng `ON CONFLICT` để instance cạnh tranh bỏ qua occurrence đã được claim. Nội dung notification generic “Đến giờ uống thuốc”; tên thuốc/chi tiết chỉ hiện sau đăng nhập, không hiển thị trên preview nhạy cảm.
4. Bệnh nhân chọn **Đã uống**: cập nhật occurrence `SENT -> DONE` có điều kiện; không hiển thị cho bác sĩ và không được dùng làm chỉ số tuân thủ. Chọn **Nhắc lại**: chỉ nhận giá trị 15 hoặc 60 phút; cập nhật `SENT -> SNOOZED`, lưu `snoozed_until`; job tìm occurrence `SNOOZED` tới giờ, đổi về `PENDING` có điều kiện và tạo attempt 2 idempotently. Bấm lặp không tạo attempt mới. Sau attempt 2 không cho snooze tiếp.
5. Đơn hết liệu trình khi ngày phòng khám hiện tại lớn hơn `dispensed_at local date + days - 1`; đơn không còn `DISPENSED` hoặc reminder bị tắt thì scheduler bỏ qua occurrence và không sửa prescription, liều, hoặc chỉ định bác sĩ. `CarePlan.ENDED` không tự hủy đơn thuốc, vì hai trạng thái độc lập.

### 4.4 Luồng dự phòng thủ công

- `PatientLayout` hiện có nút nổi mở `BookingDialog`; giữ khả năng này nhưng đổi nhãn/kiểu hiển thị thành **“Đặt thủ công”** để phân biệt vai trò dự phòng. Trang Trợ lý y tế vẫn là nội dung chính; thêm CTA dự phòng và hiển thị CTA này khi chat lỗi.
- Khi AI trả lỗi/timeout hoặc patient chọn “Đặt thủ công”, mở cùng `BookingDialog`, giữ nguyên auth/prefill đã có.
- Khách không đăng nhập tiếp tục dùng `BookingWidget` công khai; không đổi route/form của guest.

## 5. API Contract Overview

| Method | Path | Role | Request/Response sơ bộ | Ghi chú |
|---|---|---|---|---|
| POST | `/api/public/ai/chat` | Public; context cá nhân chỉ cho PATIENT | `ChatRequest` thêm `usePatientContext: boolean`; `ChatReply` hiện có | Cờ mặc định false; người dùng/hồ sơ lấy từ JWT, không từ request |
| POST | `/api/public/ai/chat/stream` | Public; context cá nhân chỉ cho PATIENT | Như `/chat`, giữ SSE contract | Consent/context không phát ra SSE |
| GET | `/api/patient/medication-reminders` | PATIENT | Danh sách thuốc đủ điều kiện + giờ hiện tại + enabled | Lọc ownership bằng `me.id()` |
| PUT | `/api/patient/medication-reminders/{prescriptionItemId}` | PATIENT | `{enabled, times[]}` → cấu hình đã lưu | Xác minh thuốc thuộc hồ sơ chính; không tin id từ client |
| POST | `/api/patient/medication-reminder-occurrences/{id}/action` | PATIENT | `{action: TAKEN \| SNOOZE, snoozeMinutes?: 15 \| 60}` | Chỉ thao tác occurrence/attempt thuộc thuốc và notification của chính user |
| — | Job tái khám hằng ngày | System | — | Không mở endpoint quản trị mới; gọi service nội bộ |
| — | Job thuốc mỗi phút | System | — | Không mở endpoint nội bộ công khai |

API chi tiết (DTO, validation, status code, lỗi ownership) cần được team API chi tiết ở phase `contract` (`needs_api_detail: true`). Schema nhiều bảng/unique coordination cần DB design (`needs_db_detail: true`).

## 6. Permission Model

- AI chat endpoint vẫn public cho guest. Context EMR chỉ được lấy khi `AuthUser` tồn tại, role `PATIENT`, cờ consent bật; server lấy hồ sơ bằng `PatientService.ownedBy(me.id())`.
- Tài khoản không phải PATIENT không được lấy context patient qua endpoint chat. Client không thể chọn patientId hoặc hồ sơ cần xem.
- API lịch thuốc và thao tác notification bắt buộc `@PreAuthorize("hasRole('PATIENT')")`; mọi query/mutation phải kiểm tra hồ sơ và dòng thuốc thuộc `me.id()`.
- Job nội bộ chạy bằng service account của ứng dụng, không expose route công khai để gửi nhắc hàng loạt. `NotificationService` chỉ nhận user id đã xác định từ dữ liệu sở hữu phía server.
- Kết quả đánh dấu “Đã uống”/“Nhắc lại” thuộc occurrence của chính patient; không đưa action state vào màn bác sĩ hoặc báo cáo tuân thủ.

## 7. Risks & Edge Cases

| Rủi ro/trường hợp | Cách xử lý trong thiết kế |
|---|---|
| Patient gửi `usePatientContext=true` nhưng không có JWT, sai role hoặc hồ sơ chính | Chỉ đọc hồ sơ khi AuthUser hợp lệ, role PATIENT và hồ sơ lấy được bằng `ownedBy(me.id())`; nếu không, tiếp tục chat không context hoặc trả lỗi nghiệp vụ phù hợp, không chấp nhận id từ client. |
| Bệnh nhân từ chối/rút lại consent giữa chat | Cờ mặc định false; trạng thái consent nằm ở client theo cuộc chat, request sau khi rút không gửi context; không ghi lại consent/hội thoại trong DB. |
| AI vẫn khẳng định chẩn đoán hoặc đưa lời khuyên không có nguồn | Không để model sinh prose y khoa tự do. Backend dựng câu trả lời từ snippet/template duyệt; LLM chỉ trả schema intent/slot/snippet ID được allowlist. Schema sai/ID lạ/model lỗi thì dùng template fallback. Regression/evaluation bổ sung nhưng không thay runtime restriction. |
| Prompt chứa dữ liệu nhạy cảm bị ghi log hoặc quá dài | Không log prompt/context; chỉ lấy tóm tắt có giới hạn, không lấy file/ảnh xét nghiệm; context chỉ sống trong request local Ollama. |
| AI service hỏng hoặc không hiểu booking | FE giữ CTA mở `BookingDialog`; không chặn form thủ công hay form guest. |
| Job 09:00 chạy hai lần hoặc nhiều instance | Atomic insert-on-conflict với `dedupe_key`, transaction gửi một lần; job có thể chạy lại an toàn và batch tiếp tục nếu một recipient lỗi. |
| Bệnh nhân đặt lịch sau khi danh sách job được quét nhưng trước khi gửi | Booking và reminder dùng chung patient advisory lock; reminder re-check eligibility sau khi giữ lock và commit insert trước khi nhả lock. |
| Bệnh án tái khám bị thay đổi hoặc bệnh án cũ có nhắc | Dùng query “bệnh án đã ký gần nhất” và điều kiện follow-up hiện hành; dedupe key gắn record id + mốc ngày. |
| Prescription có dosage dạng chữ, không có lịch giờ có cấu trúc | Không parse văn bản. Patient đặt giờ riêng từng thuốc. |
| Prescription hết hạn/đổi thuốc/đã dừng | Chỉ `DISPENSED`, còn trong `dispensed_at + days`, và reminder enabled mới đủ điều kiện gửi. Patient tắt reminder để dừng; `CarePlan.ENDED` không tự kết thúc toa. Chưa có chức năng bác sĩ “ngừng thuốc” từng item; nếu cần đó là scope riêng của Bác sĩ. |
| Patient thử truy cập thuốc/notification của user khác | Backend chỉ query theo user id từ JWT và kiểm `prescription_item -> appointment -> patient.owner_user_id`; lỗi không để lộ bản ghi của người khác. |
| Lời nhắc để lộ dữ liệu trên thiết bị dùng chung | Preview dùng nội dung chung, không có chẩn đoán/liều/chi tiết sức khỏe; chi tiết xem sau đăng nhập ở khu bệnh nhân. |
| Múi giờ, thời điểm DST/lệch ngày | Toàn bộ mốc theo `Asia/Ho_Chi_Minh`; lưu thời điểm occurrence dạng `TIMESTAMPTZ`, giờ uống dạng `TIME` + ngày theo timezone phòng khám. |

## 8. Đối chiếu AC → thiết kế

| BA AC | Thành phần thiết kế |
|---|---|
| AC-01..AC-08 | §4.1, §4.4; giữ AI booking/service hiện có và `PatientLayout` booking dialog |
| AC-09..AC-15 | §2, §3.4, §4.1, §6 |
| AC-16..AC-20 | §3.1, §4.2 |
| AC-21..AC-26 | §3.2–3.3, §4.3, §5–6 |
| AC-27..AC-28 | Không đổi data contract hồ sơ/xét nghiệm; regression kiểm `MedicalProfilePage`/`RecordSummaryTabs` |

## 9. Gợi ý cho TL trước khi dev

- Đề nghị `needs_db_detail: true`: nhiều bảng/quan hệ mới và migration cần unique constraint/idempotency.
- Đề nghị `needs_api_detail: true`: nhiều endpoint mới/đổi liên quan consent, cấu hình lịch thuốc và thao tác notification.
- Các vùng nhạy cảm theo conventions: `ai`, `emr`, `patient`, `pharmacy`, `notification`, `db/migration`; yêu cầu reviewer độc lập và integration test quyền/ownership.
- Trước khi implement migration phải fetch `origin/main`, lấy version cao nhất mới nhất và kiểm DB đích; tuyệt đối không chạy ứng dụng/test lên DB không xác minh được.