# TECH REVIEW REPORT: Trợ lý AI — bác sĩ trực, gợi ý bác sĩ, đặt lịch qua chat

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead (Flow C, không có SA — hướng kỹ thuật ghi ngay dưới đây làm design)
- **Revision Round:** 1

## 0. Hướng kỹ thuật (design rút gọn)

Không đổi schema, không thêm endpoint đặt lịch. Đổi contract `ChatReply` (thêm trường, không bỏ trường cũ).

**Backend**

1. `schedule`: `WorkScheduleService.duty(from, to)` → `List<DutyRow(date, workShiftId, shiftName, start, end,
   doctorUserId, fullName, specialtyId, specialtyName)>` từ `assignments.findByWorkDateBetween` + `activeShifts()` +
   `catalog.doctorOptions()` (chỉ bác sĩ hoạt động, ca đang bật).
2. `booking`: `AppointmentService.pastDoctorsOf(userId)` → `List<(doctorUserId, lastVisitDate)>` — hồ sơ chính
   `patients.ownedBy(userId)`, lịch `DONE`, lấy max ngày theo bác sĩ (staffId → userId qua catalog). Chỉ tên/ngày (AC-26).
3. `ai`: `AiChatService.prepare(messages, image, ip, AuthUser me)`:
   - System prompt thêm: "Bây giờ: <thứ, dd/MM/yyyy HH:mm>" + khối **Lịch trực 7 ngày tới** gọn (mỗi dòng một ngày:
     `T2 14/12 — Sáng 07:00–11:30: BS A (Nội), BS B (Nhi); Chiều …`), ca hôm nay đã kết thúc bỏ đi. Khách là PATIENT
     → thêm khối "Bác sĩ đã khám cho khách: BS A (Nội) 02/11/2026".
   - Hướng dẫn mới: trả lời ai trực theo lịch (AC-16..18), có khoa thì nhắc ngắn bác sĩ + ca gần nhất, câu cuối hỏi đặt
     lịch + thời gian (AC-27), quy trình chốt (AC-28, AC-32, AC-33), không cấp cứu/hỏi lại thì không mời (AC-22).
   - Thẻ cuối mở rộng, giữ phần cũ: `[[KHOA: …; CAP_CUU: …; DAT: <yyyy-MM-dd>|<tên ca>|<tên bác sĩ hoặc KHONG>|<họ
     tên hoặc ->|<SĐT hoặc ->]]`, chỉ có `DAT` khi khách đã chốt đủ. Regex `TAG` nhận cả thẻ cũ (không `DAT`).
   - `finish()` tính bằng code, không tin model: `doctors` = tối đa 3 `SuggestedDoctor` của khoa gợi ý (từng khám trước
     theo AC-24, rồi ca gần nhất) từ `duty`; `booking` = `BookingDraft(date, workShiftId, shiftName, start, end,
     specialtyId, specialtyName, doctorUserId, doctorName, designationFee, fullName, phone)` chỉ khi khớp được ngày trong
     cửa sổ + ca đang bật + (bác sĩ có trực ca đó và nhận chỉ định); không khớp → `booking = null`. Cấp cứu → cả hai rỗng.
4. `AiChatController`: nhận `@AuthenticationPrincipal AuthUser me` (null với khách; JwtAuthFilter đã bỏ qua token hỏng
   trên `/api/public/**`). Role ≠ PATIENT coi như khách (AC-26).

**Web (`features/support/AiChatWidget.tsx`)**

5. `fetch` stream gửi kèm `Authorization` từ `tokenStore` (`@/shared/api/http`).
6. Dưới câu trả lời: danh sách `doctors` (bấm → gửi câu "Tôi muốn đặt lịch với BS X, <ca> <ngày>"). `booking` có →
   thẻ xác nhận (AC-29); khách vãng lai thiếu họ tên/SĐT thì thẻ có 2 ô nhập (cùng regex form trang chủ). "Xác nhận"
   gọi `bookingApi.guest` / `bookingApi.patient` (import qua `@/features/landing`), thành công hiện mã lịch; lỗi hiện
   `message` của server (AC-31). "Sửa" = đóng thẻ, khách gõ tiếp.

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt. AC-16..19 → (1)+(3) prompt; AC-20..23 → (3) `doctors` + (6); AC-24..26 → (2)+(3)+(4);
  AC-27..33 → prompt + thẻ `DAT` + (6); AC-34 giữ nút cũ; AC-35 không lưu gì thêm. GĐ-02 (đặt cho mình), GĐ-03 (không
  xét sức chứa khi gợi ý), GĐ-04 (chỉ định chỉ bác sĩ nhận chỉ định) có trong (3).
- **Kiến trúc & Pattern:** Đạt — `ai` gọi service của `schedule`/`booking`, không chạm repository khác module; đặt lịch
  dùng lại endpoint sẵn có nên không lặp quy tắc.
- **Dữ liệu & API Contract:** Đạt — `ChatReply` thêm `doctors`, `booking`; `scripts/ai_eval.py` chỉ đọc
  `reply/specialty/emergency` nên không vỡ.
- **Bảo mật & Phân quyền:** Đạt — đặt lịch vẫn qua endpoint có rate limit + validate; bệnh nhân không truyền id từ
  client; lịch sử khám chỉ lấy từ JWT.

## 2. Danh sách hành động (Action Items)

1. **Ngân sách token:** context 8192 (`OLLAMA_CONTEXT_LENGTH`). Khối lịch trực phải gọn (một dòng/ngày, tên khoa viết
   ngắn); đo token prompt có ảnh + 10 tin lịch sử, phải < ~7000. Vượt thì chỉ đưa 3 ngày tới vào prompt (gợi ý bác sĩ
   vẫn tính đủ 7 ngày bằng code).
2. **Không tin model cho đặt lịch:** mọi id trong `BookingDraft` do server ánh xạ từ tên + kiểm lại với `duty`; web chỉ
   gửi id từ `booking`. Tên bác sĩ không khớp duy nhất → `booking = null`.
3. **Giờ phòng khám:** mọi "hôm nay/bây giờ" dùng `Asia/Ho_Chi_Minh` + `clock` của service (test được).
4. `warmUp()` dùng cùng hàm dựng prompt (khách vãng lai) để cache prompt Ollama vẫn trúng phần đầu; khối thay đổi theo
   người (bác sĩ từng khám, giờ hiện tại) đặt **cuối** system prompt.
5. Test: unit `AiChatServiceTest` cho parse thẻ `DAT` (đủ / thiếu / tên sai / ngoài cửa sổ / cấp cứu), xếp `doctors`
   (từng khám trước, tối đa 3, bỏ ca đã qua); `pastDoctorsOf` chỉ lấy DONE của hồ sơ chính. Chạy lại
   `scripts/ai_eval.py` không tụt so với 24/24.
6. Sửa `symptom-guide.md`/prompt thì cập nhật AC trong `docs/tasks/ai-chat-ba-spec.md` khi distill (knowledge_impact
   partial).
