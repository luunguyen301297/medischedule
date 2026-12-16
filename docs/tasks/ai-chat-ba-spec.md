# ai-chat — Nút chat với AI ở trang chủ (Flow C, Solo)

Mục tiêu demo: khách ở trang chủ hỏi trợ lý AI (Gemma 4 E4B chạy local qua Ollama), được gợi ý chuyên khoa có thật của
phòng khám; triệu chứng nguy hiểm thì luôn được khuyên đi cấp cứu.

## Acceptance criteria

- AC-01: Trang chủ có nút tròn "Chat với trợ lý AI" ngay phía trên nút CSKH, hiện cho mọi người xem trang chủ (cả vai trò
  khác, vì AI không gắn tài khoản).
- AC-02: Bấm nút mở khung chat (cùng kiểu khung CSKH); mở khung AI thì khung CSKH đang mở tự thu lại và ngược lại.
- AC-03: Gửi câu hỏi → hiện "Trợ lý đang trả lời…" → hiện câu trả lời tiếng Việt.
- AC-04: Khi AI gợi ý chuyên khoa, tên khoa phải nằm trong danh sách chuyên khoa đang hoạt động; câu trả lời kèm nút
  "Đặt lịch khám" cuộn tới form đặt lịch.
- AC-05: Tin nhắn cuối có dấu hiệu cấp cứu (đau ngực, khó thở, co giật, ngất…) → luôn hiện cảnh báo gọi 115 / tới cấp cứu,
  bất kể model trả lời gì.
- AC-06: AI lỗi / quá thời gian → bong bóng báo lỗi kèm "Gửi lại", không mất câu hỏi.
- AC-07: Mỗi IP tối đa 20 câu / 10 phút (429 RATE_LIMITED); câu hỏi ≤ 1000 ký tự; lịch sử gửi kèm tối đa 10 tin.
- AC-08: Hội thoại không lưu DB; tải lại trang là mất (demo).
- AC-09 (task ai-clinic-info): AI trả lời được địa chỉ, hotline, giờ làm việc, ca khám, phí khám + phí chỉ định theo
  khoa, bác sĩ theo khoa — đọc từ DB mỗi lần hỏi (admin sửa là có hiệu lực ngay); hỏi điều không có thì mời gọi hotline,
  không bịa. Khoa ngừng hoạt động không đưa vào. Phí khám theo khoa được phép công khai cho khách vãng lai (PO xác nhận 2026-12-02).
- AC-10 (task ai-symptom-guide): khách tả triệu chứng → AI nêu lý do hợp khoa (không chẩn đoán tên bệnh), mức độ khẩn
  (khám hôm nay / vài ngày tới), dấu hiệu nặng hơn cần đi cấp cứu, mời đặt lịch; trẻ em ưu tiên Nhi; triệu chứng quá mơ
  hồ thì hỏi lại một câu. Bảng triệu chứng → khoa ở `backend/src/main/resources/ai/symptom-guide.md` (sửa được không cần
  code, dòng của khoa ngừng tự bị bỏ). Trẻ dưới 3 tháng sốt, mất thị lực đột ngột → cấp cứu. Đo bằng 24 câu: 19/22 (trước) → 24/24.

- AC-11 (task ai-chat-stream): câu trả lời hiện chữ dần; chữ đầu tiên hiện sau ~1–2 giây thay vì chờ cả câu. Gợi ý khoa
  và cảnh báo cấp cứu hiện khi câu trả lời xong. Lỗi giữa chừng → báo lỗi kèm "Gửi lại", không mất câu hỏi.
- AC-12 (task ai-derm-image): khung AI có nút "Gửi ảnh da". Chọn ảnh JPG/PNG/WebP → lần đầu mỗi phiên trang hỏi đồng ý
  ("ảnh chỉ dùng để AI xem, không được lưu") → ảnh thu nhỏ hiện trên ô nhập, bỏ được → khách gõ thêm mô tả (vị trí, bao
  lâu, ngứa hay đau) rồi gửi. Ảnh hiện trong bong bóng của khách.
- AC-13: AI mô tả những gì thấy (vị trí, màu, dạng tổn thương, phân bố, ranh giới), nêu 2–3 khả năng thường gặp kèm
  câu "chỉ là khả năng, bác sĩ cần khám để kết luận" (PO duyệt 2026-12-02), hỏi thêm điều khách chưa kể, dặn chăm sóc
  không dùng thuốc, rồi gợi ý khoa + mức độ khẩn. Không mở đầu bằng xin lỗi, không khẳng định bệnh, không kê thuốc. Ảnh không phải da / quá mờ → nói không xem được, mời mô tả bằng chữ. Dấu hiệu cấp cứu vẫn cảnh báo.
- AC-14: ảnh không lưu ở server (không DB, không MinIO, không ghi log), chỉ gửi kèm câu hỏi đó; câu sau không gửi lại ảnh
  cũ. Tải lại trang là mất.
- AC-15: ảnh gốc tối đa 10 MB; trình duyệt thu nhỏ còn cạnh dài 768 px JPEG trước khi gửi. Sai định dạng / quá lớn → báo
  lỗi rõ, không gửi. Server từ chối ảnh > 1,5 MB hoặc không phải JPEG/PNG/WebP (400).

## Thiết kế

- API `POST /api/public/ai/chat` (public theo `/api/public/**`).
  Request `{ messages: [{ role: "user"|"assistant", content }] }` (1–10 tin, tin cuối là user, mỗi tin ≤ 1000 ký tự).
  Response `{ reply, specialty: string|null, emergency: boolean }`. Lỗi: 400 VALIDATION, 429 RATE_LIMITED,
  503 AI_UNAVAILABLE.
- Backend module `ai`: `AiChatController` → `AiChatService` gọi Ollama `/v1/chat/completions` (RestClient,
  `reasoning_effort: none` để trả lời trong vài giây, `response_format: json_object`). System prompt chứa danh sách
  chuyên khoa từ `ClinicCatalogService.activeSpecialtyOptions()`. Specialty model trả về không có trong danh sách → null.
  Cấp cứu: model báo HOẶC khớp từ khoá cứng phía server (model nhỏ đã trả sai khi thử).
- Cấu hình: `app.ai.base-url` (`AI_BASE_URL`, mặc định `http://localhost:11440/v1`), `app.ai.model` (`OLLAMA_MODEL`, dùng chung với docker compose,
  mặc định `gemma4:e4b`), đọc bằng `@Value`.
- Không bảng mới, không migration, không đổi quyền.
- Web: `AiChatWidget` đặt trong feature `support` để dùng lại `MessageBubble`, `Composer`, `support.css`; export qua
  `index.ts`, gắn vào `LandingLayout`.

Bỏ qua (demo): stream từng chữ, lưu lịch sử, chọn sẵn chuyên khoa trong form đặt lịch.

## Thiết kế streaming (task ai-chat-stream)

- Model trả chữ thường (bỏ JSON), dòng cuối là thẻ `[[KHOA: <tên khoa|KHONG>; CAP_CUU: CO|KHONG]]`; server giữ lại phần
  từ `[[` trở đi, không gửi cho khách. Thiếu thẻ → không gợi ý khoa, cấp cứu vẫn có từ khoá cứng.
- `POST /api/public/ai/chat/stream` (body như `/chat`) trả `text/event-stream`: `delta {text}` nhiều lần, rồi
  `done {reply, specialty, emergency}`; lỗi khi đang sinh → `error {code, message}`. Kiểm đầu vào / rate limit chạy
  trước khi mở stream nên lỗi đó vẫn là JSON 400 / 429 như cũ. `/chat` giữ nguyên (dùng cho `scripts/ai_eval.py`), cùng
  prompt.
- Backend đọc stream của Ollama (`stream: true`) trên virtual thread, đẩy qua `SseEmitter` (timeout 120 s).
- Web: tách phần đọc SSE trong `shared/api/sse.ts` thành `readEventStream` dùng chung; khung AI dùng `fetch` POST.

## Thiết kế ảnh da liễu (task ai-derm-image)

- `ChatRequest` thêm `image` (tuỳ chọn, base64 không có tiền tố `data:`). Server giải mã, kiểm ≤ 1,5 MB và magic bytes
  JPEG/PNG/WebP; gắn ảnh vào tin user cuối theo dạng OpenAI `content: [{type: text}, {type: image_url, url: data:...}]`
  (Ollama hỗ trợ; `gemma4:e4b` có khả năng `vision`). Cả `/chat` và `/chat/stream` nhận.
- Prompt thêm quy tắc xem ảnh (mô tả, không chẩn đoán, ảnh không phải da thì nói không xem được). Không log nội dung ảnh.
- Web: nút đính ảnh + `Modal.confirm` đồng ý (một lần mỗi phiên trang), thu nhỏ bằng canvas, xem trước trên ô nhập,
  ảnh của lượt đó hiện trong bong bóng (object URL, không gửi lại ở lượt sau).
- Không dùng bảng `ai_analysis` / MinIO (đó là cho khu bệnh nhân có lưu và bác sĩ duyệt — làm sau nếu cần).

## Lịch trực, gợi ý bác sĩ, đặt lịch qua chat (task ai-doctor-booking)

Chi tiết: `docs/tasks/ai-doctor-booking-ba-spec.md` (AC-16..37), `docs/reviews/design-review-ai-doctor-booking.md`,
kết quả test `docs/tests/ai-doctor-booking-test-cases.md`. Điều cần nhớ khi sửa tiếp:

- System prompt (bảng khoa, bảng triệu chứng, lịch trực 7 ngày, phí) phải giữ y hệt giữa các lượt để Ollama dùng lại
  cache: giờ hiện tại, hướng dẫn xem ảnh, lịch tra sẵn theo câu khách hỏi đặt ở tin user cuối. Một dòng đổi theo phút
  trong system prompt làm mỗi câu mất 2–3 phút thay vì 13–58 s.
- Model nhỏ hay nói sai nên server chốt: có thẻ đặt lịch thì câu trả lời là câu tóm tắt do server viết; không có lịch
  thì câu "đã đặt / đã xác nhận" bị thay (cả khi đang stream); câu trả lời rỗng có câu dự phòng. Lịch chỉ tạo khi khách
  bấm "Xác nhận đặt lịch" (gọi đúng API của form trang chủ).
- Khung chat hiện từng câu đã trọn; câu trả lời chia 2–3 đoạn.
- Giới hạn đã biết: tra sẵn chỉ bắt "hôm nay / mai / thứ X / dd/MM", tên ca, khoa, bác sĩ — cách nói khác ("cuối tuần
  này", "3 hôm nữa") model tự đọc bảng, có thể sai ca; khi chưa có thẻ, model đôi lúc vẫn nêu phí chỉ định cho bác sĩ
  không nhận chỉ định (thẻ thì đúng). Câu đầu sau khởi động / đổi lịch / sang ngày vẫn ~2 phút.

## TL review

APPROVED (inline): không đổi schema/quyền, endpoint đơn, theo pattern public + rate limit sẵn có. `needs_api_detail:
false`, `needs_db_detail: false`.
