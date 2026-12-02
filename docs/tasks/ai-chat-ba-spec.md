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

## TL review

APPROVED (inline): không đổi schema/quyền, endpoint đơn, theo pattern public + rate limit sẵn có. `needs_api_detail:
false`, `needs_db_detail: false`.
