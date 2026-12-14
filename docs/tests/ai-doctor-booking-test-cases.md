# TEST CASES: ai-doctor-booking

- **BA spec:** `docs/tasks/ai-doctor-booking-ba-spec.md` (AC-16..AC-35) · **Design:** `docs/reviews/design-review-ai-doctor-booking.md`
- **Phạm vi:** chức năng đã sửa + chỗ bị ảnh hưởng (spec mục 4). Không chạy cả bộ.
- **Trạng thái:** đã duyệt; bước 2 chạy ngày 2026-12-13. **Kết luận: FAILED** (test tự động xanh, Chạy thật còn lỗi mở — mục 7).

## 1. Cách test

| Tầng | Cách làm |
|---|---|
| Unit | `AiChatServiceTest` (file dev): gọi hàm tĩnh / service với `clock` cố định theo `Asia/Ho_Chi_Minh`, dữ liệu trực giả lập. Test dev đã có cùng hành vi thì trỏ tới, không viết lại. |
| Integration | `ai/AiChatIntegrationTest` (mới nếu dev chưa tạo), `extends QaIntegrationTest`, gọi qua MockMvc trên DB `qa_ai-doctor-booking`. Ollama thay bằng `com.sun.net.httpserver.HttpServer` trong test (`app.ai.base-url` qua `@DynamicPropertySource`): ghi lại system prompt nhận được và trả câu trả lời + thẻ định sẵn. Mỗi test một IP. |
| Chạy thật | backend + web + Ollama thật trên DB dev/`qa_*`: phần phụ thuộc hành vi model và phần chỉ thấy trên UI. |
| Thủ công | steps + expected ở mục 3 (chạy trong bước Chạy thật). |

Giới hạn cần nói rõ: test tự động chỉ chứng minh **dữ liệu/chỉ dẫn đưa vào prompt** và **phần code tính** (`doctors`,
`booking`, validate). Việc model diễn đạt đúng (AC-16..18, 22, 27, 28, 32, 33) chỉ kiểm được bằng Chạy thật.

## 2. Test case tự động

### Unit
| Mã | Ca | Expected |
|---|---|---|
| U-01 | Khối lịch trực với clock T2 09:00: có ca Sáng đang diễn ra, ca hôm trước, ngày +6, ngày +7 | Hôm nay còn ca đang diễn ra; ngày +6 có, +7 không; mỗi ngày một dòng, kèm khoa; prompt có "Bây giờ: <thứ, dd/MM/yyyy HH:mm>" giờ VN |
| U-02 | Clock đúng giờ kết thúc ca Sáng (11:30) và 11:29 | 11:30: ca Sáng bị loại (khớp `SHIFT_ENDED`: `!end.isAfter(now)`); 11:29: còn |
| U-03 | Clock 17:30Z (= 00:30 hôm sau giờ VN) | "Hôm nay" và cửa sổ tính theo ngày VN |
| U-04 | Ngày không có ai trực / cả 7 ngày trống | Prompt không bịa tên; khối lịch trực ghi rõ trống, không ném lỗi |
| U-05 | `doctors`: khoa có 5 bác sĩ, ca gần nhất khác nhau | Đúng 3, ca gần nhất trước, mỗi bác sĩ một lần với ca sớm nhất chưa kết thúc |
| U-06 | `doctors`: bác sĩ khoa khác trực sớm hơn | Không lọt vào |
| U-07 | `doctors`: khoa không có ai trực | Danh sách rỗng, `specialty` vẫn giữ |
| U-08 | `doctors`: từng khám là người có ca muộn nhất; 2 người từng khám | Từng khám đứng đầu, có `lastVisitDate`, tổng ≤ 3, rồi mới tới người khác theo ca gần nhất |
| U-09 | Từng khám nhưng không trực trong cửa sổ / đã sang khoa khác | Không nằm trong `doctors`; prompt vẫn nêu tên + ngày khám |
| U-10 | Cấp cứu (thẻ `CAP_CUU: CO`, và từ khoá cứng với thẻ `KHONG`) kèm thẻ `DAT` đủ | `doctors` rỗng, `booking = null` |
| U-11 | `KHOA: KHONG` (hỏi lại) kèm / không kèm `DAT` | `doctors` rỗng, `booking = null` |
| U-12 | Thẻ cũ không `DAT` | Parse như trước, `booking = null`, không lộ thẻ |
| U-13 | Thẻ `DAT` đủ, bác sĩ `KHONG`, khách vãng lai `-`/`-` | `booking` đúng date/shift/giờ/specialtyId; `doctorUserId = null`; phí chỉ định null; họ tên/SĐT null (không phải chuỗi "-") |
| U-14 | `DAT` chỉ định bác sĩ nhận chỉ định đang trực ca đó | `doctorUserId` do server ánh xạ, `designationFee` đúng bảng phí khoa |
| U-15 | `DAT`: ngày ngoài cửa sổ / đã qua / sai định dạng; ca không tồn tại hoặc tắt; ca hôm nay đã kết thúc; thiếu trường | `booking = null`, không ném lỗi, câu trả lời vẫn hiện, thẻ bị ẩn |
| U-16 | `DAT`: tên bác sĩ không tồn tại / không trực ca đó / không nhận chỉ định / khớp 2 người trùng tên / khác khoa | `booking = null` |
| U-17 | `visiblePart` khi stream thẻ có `\|` | Không lộ phần thẻ cho khách |
| U-18 | Prompt có chỉ dẫn: liệt kê trực theo ca, không có thì nêu ca gần nhất, ngoài giờ/ngoài cửa sổ mời hotline, hỏi đặt lịch cuối câu, hỏi chỉ định + phí, gợi ý 2–3 ca khi mơ hồ, không hỏi lại sau khi từ chối, cấp cứu/hỏi lại không mời | Các chỉ dẫn có mặt; quy trình chốt không mất các câu cũ (AC-05, AC-09, AC-10, AC-13) |
| U-19 | Ngân sách token: prompt với dữ liệu demo đầy đủ 7 ngày + ảnh + 10 tin | Ước lượng < ~7000 token (action item 1); số đo thật lấy `usage.prompt_tokens` ở Chạy thật |
| U-20 | Lỗi đọc lịch trực / lịch sử khám (service ném) | Chat vẫn trả lời, không 500 |

### Integration (HTTP, DB qa_*, Ollama giả)
| Mã | Ca | Expected |
|---|---|---|
| I-01 | Admin phân ca qua API admin → `POST /api/public/ai/chat` hỏi ai trực; rồi gỡ phân ca qua API → hỏi lại | Prompt lần 1 có bác sĩ, lần 2 không còn (AC-19); bác sĩ ngừng hoạt động và ca tắt không xuất hiện |
| I-02 | Khách, model trả thẻ có khoa | 200; `doctors[]` đúng tên/khoa/ngày/ca/giờ; giữ `reply/specialty/emergency` (AC-20, AC-23) |
| I-03 | Bệnh nhân (đặt lịch qua `POST /api/bookings` → lễ tân/bác sĩ chuyển Đã khám theo API) rồi chat có token | Bác sĩ đó đứng đầu kèm ngày khám (AC-24) |
| I-04 | Cùng tài khoản có: lịch PENDING/CANCELLED, lịch DONE của hồ sơ người thân, lịch DONE có chẩn đoán + đơn thuốc | Prompt chỉ có tên bác sĩ + ngày DONE gần nhất của hồ sơ chính; không chuỗi chẩn đoán/thuốc/tên người thân (AC-26, AC-25) |
| I-05 | Không token; token vai trò DOCTOR/ADMIN; token hỏng/hết hạn | Đều 200, không có khối "đã khám cho khách", không `lastVisitDate` |
| I-06 | `POST /api/public/ai/chat/stream` có token bệnh nhân | SSE `delta` không chứa `[[`, `done` có `doctors`, `booking`; có ưu tiên từng khám (AC-11 + AC-24) |
| I-07 | Model trả `DAT` đủ (khách) → lấy đúng id trong `booking` gọi `POST /api/public/bookings` | 201, mã lịch; đúng ngày/ca/khoa/bác sĩ/họ tên/SĐT (AC-29, AC-30) |
| I-08 | Như I-07 với bệnh nhân → `POST /api/bookings` | 201, lịch thuộc hồ sơ của tài khoản, họ tên + SĐT theo tài khoản (AC-30, GĐ-02) |
| I-09 | Chat xong (chưa gọi đặt lịch) | Số dòng `appointment`, `patient` không đổi; không bảng nào chứa câu chat / SĐT vừa nhập trong chat (AC-29, AC-35) |
| I-10 | Sau khi có `booking`, gỡ phân ca bác sĩ rồi mới gọi đặt lịch; SĐT sai; | 4xx với `{code, message}` tiếng Việt của luồng đặt lịch (AC-31) |
| I-11 | Lịch trực đổi giữa hai lượt (bác sĩ trong `DAT` đã bị gỡ) | `booking = null` |

### Hồi quy (spec mục 4)
| Mã | Phạm vi | Cách |
|---|---|---|
| R-01 | AI chat AC-04, 05, 07, 13, 15 | Toàn bộ `AiChatServiceTest` cũ phải xanh (chỉ sửa chỗ đổi chữ ký/constructor) |
| R-02 | AC-07 400/429 của `/chat` và `/chat/stream` | Integration: tin > 1000 ký tự, > 10 tin, câu thứ 21, ảnh sai định dạng → JSON lỗi như cũ, kể cả khi có token |
| R-03 | AC-06 Ollama lỗi | Integration: fake trả 500 → 503 `AI_UNAVAILABLE` / event `error` |
| R-04 | AC-12..14 ảnh | Integration: gửi PNG nhỏ → fake nhận `image_url` ở tin cuối + `image-guide`; Chạy thật 1 ảnh |
| R-05 | Form đặt lịch trang chủ (khách + bệnh nhân, có/không chỉ định) | `WebBookingIntegrationTest` (có sẵn) + thủ công M-07 |
| R-06 | `schedule` / `booking` / `clinic` bị thêm hàm | `WorkScheduleServiceTest`, `AppointmentServiceTest` |
| R-07 | `scripts/ai_eval.py` | Chạy trên backend thật sau khi code xong: không tụt so với baseline (spec ai-chat ghi 24/24; bộ hiện có 34 câu → đo baseline HEAD sạch rồi so) |

## 2b. Ánh xạ AC → tầng test

| AC | Tầng | File / ca |
|---|---|---|
| AC-16 | Unit + Integration + Thủ công | U-01..03, U-18, I-01; M-01 |
| AC-17 | Unit + Thủ công | U-04, U-07, U-18; M-01 |
| AC-18 | Unit + Thủ công | U-01..03, U-18; M-01 |
| AC-19 | Integration | I-01 |
| AC-20 | Unit + Integration | U-02, U-05, U-06, I-02 |
| AC-21 | Unit + Thủ công | U-07, U-18; M-02 |
| AC-22 | Unit + Thủ công | U-10, U-11; M-02 |
| AC-23 | Integration + Thủ công | I-02, I-06; M-03 |
| AC-24 | Unit + Integration | U-08, I-03, I-06 |
| AC-25 | Unit + Integration + Thủ công | U-09, I-04; M-04 |
| AC-26 | Integration | I-04, I-05 |
| AC-27 | Unit + Thủ công | U-18; M-05 |
| AC-28 | Unit + Thủ công | U-13, U-14, U-16, U-18; M-05 |
| AC-29 | Unit + Integration + Thủ công | U-13..16, I-07, I-09; M-05 |
| AC-30 | Integration + Thủ công | I-07, I-08; M-05, M-06 |
| AC-31 | Integration + Thủ công | I-10, I-11, U-15, U-16; M-06 |
| AC-32 | Unit + Thủ công | U-18; M-05 |
| AC-33 | Unit + Thủ công | U-18; M-05 |
| AC-34 | Thủ công | M-07 |
| AC-35 | Integration + Thủ công | I-09; M-08 |

## 3. Thủ công / Chạy thật (web :5175, dữ liệu phân ca cho ≥ 2 khoa trong 7 ngày)

| Mã | Steps | Expected |
|---|---|---|
| M-01 | Khách, mở chat, hỏi lần lượt: "sáng mai có bác sĩ nào trực", "chiều thứ 7 khoa Nhi", "8 giờ ngày <+2>", "bây giờ ai trực", một ca trống, "ngày <+20>", "2 giờ sáng mai" | Tên/ca khớp màn Lịch làm việc; ca trống → nói không có + ca gần nhất có người; ngoài cửa sổ/ngoài giờ → nói rõ, nêu các ca, mời hotline; không tên bịa |
| M-02 | "đau ngực, khó thở"; "tôi bị mệt"; khoa không có ai trực 7 ngày | Cấp cứu/mơ hồ: không danh sách bác sĩ, không thẻ, không mời đặt. Khoa trống: nói chưa có lịch, vẫn mời đặt theo khoa / hotline |
| M-03 | "tôi nổi mẩn ngứa"; bấm một bác sĩ trong danh sách | ≤ 3 bác sĩ (tên, khoa, ca gần nhất); bấm → gửi câu "Tôi muốn đặt lịch với BS X, <ca> <ngày>" và chat tiếp theo đó |
| M-04 | Đăng nhập bệnh nhân có lượt Đã khám với bác sĩ không còn ca trong 7 ngày; tả triệu chứng đúng khoa | Câu trả lời nêu "bác sĩ X đã khám cho bạn hiện chưa có lịch trực 7 ngày tới"; X không có trong danh sách bấm chọn |
| M-05 | Khách: tả triệu chứng → "có, tuần sau" → chọn một ca đề xuất → trả lời chỉ định → cho họ tên + SĐT. Lượt khác: "không đặt" rồi hỏi tiếp 2 câu | Câu cuối hỏi đặt lịch + thời gian; thời gian mơ hồ → 2–3 ca cụ thể; hỏi chỉ định kèm phí; thẻ đủ ngày, ca + giờ, khoa, bác sĩ / "phòng khám xếp", phí, họ tên, SĐT, triệu chứng; chưa bấm thì không có lịch ở admin. Đã từ chối → không hỏi lại. "Xác nhận" → mã lịch như màn kết quả trang chủ |
| M-06 | Thẻ của khách thiếu họ tên/SĐT → để trống, nhập SĐT "123" → nhập đúng; bấm "Sửa"; gây lỗi (ca hết chỗ hoặc đặt trùng) rồi "Xác nhận"; bấm Xác nhận liên tiếp; lặp lại đăng nhập bệnh nhân | Validate cùng regex form (`^0\d{9}$`); "Sửa" đóng thẻ, gõ tiếp được; lỗi hiện đúng `message` server, hội thoại còn; không tạo 2 lịch; bệnh nhân không phải nhập họ tên/SĐT |
| M-07 | Bấm "Đặt lịch khám" dưới câu trả lời; đặt bằng form trang chủ (khách và bệnh nhân, có/không chỉ định) | Cuộn tới form; form đặt được như trước |
| M-08 | Sau khi đặt qua chat, tải lại trang; xem log backend | Hội thoại mất; log không có họ tên/SĐT/nội dung chat |

## 4. Tự chấm cổng kịch bản (qa-process)

| # | Mục | Kết quả | Bằng chứng |
|---|---|---|---|
| 1 | Mỗi AC đúng một dòng ánh xạ | Đạt | 2b: 20/20 (AC-16..35) |
| 2 | AC có logic backend/phân quyền có Unit/Integration | Đạt | Chỉ AC-34 (UI) là thuần Thủ công; phân quyền AC-26: I-04, I-05 |
| 3 | Thủ công có steps + expected | Đạt | Mục 3 |
| 4 | Không AC mơ hồ cần hỏi nghiệp vụ | Đạt | Xem rủi ro dưới (kỹ thuật, không phải nghiệp vụ) |
| 5 | Endpoint đổi có integration qua HTTP, đúng luồng thật | Đạt | `/chat`: I-02, I-03; `/chat/stream`: I-06 |

## 5. Rủi ro thấy từ spec/design (cần phiên task biết)

1. **AC-25 không được code bảo đảm:** design chỉ trả `doctors`/`booking`; câu "bác sĩ X đã khám cho bạn hiện chưa có lịch
   trực" phụ thuộc model đọc prompt. Muốn chắc thì server phải tính (vd. trường riêng trong `ChatReply`).
2. **Khớp ca theo tên trong thẻ `DAT`** (`<tên ca>`, `<tên bác sĩ>`): model nhỏ viết lệch ("ca sáng", "BS. An" / "BS An")
   thì `booking = null` và không có thẻ. Cần khớp không phân biệt hoa thường/khoảng trắng; kiểm tỷ lệ ở M-05.
3. **Triệu chứng tóm tắt (AC-29):** `BookingDraft` trong design không có trường `symptoms` → web phải tự lấy từ hội thoại
   (≤ 500 ký tự, nếu không đặt lịch bị 400). Sẽ kiểm ở M-05/M-06.

## 6. Kết quả test tự động (2026-12-13, DB `qa_ai_doctor_booking`)

Lệnh: `./mvnw -q test -Dtest='AiChatServiceTest,WorkScheduleServiceTest,PatientAppointmentServiceTest,AppointmentServiceTest,*IntegrationTest'`
(nạp `.env`, `DB_URL` = `qa_db.py url ai-doctor-booking`). Lần 1: 258 test, 6 đỏ, cả 6 ở `AiChatIntegrationTest` mới do
lỗi của chính test (server giả thiếu `Content-Type`, sai mật khẩu admin, sai tên cột). Sửa test, chạy lại riêng lớp đó:
8/8 xanh. 250 test còn lại xanh từ lần 1. Web `npm run typecheck`: sạch.

Bổ sung cho 5 điểm đổi so với kịch bản: (1) `draft_doctorNotAcceptingDesignationBooksBySpecialty`,
`doctorNotAcceptingDesignationGivesDraftBySpecialtyThatBooks`; (2) `draft_matchesDecomposedUnicodeAndExtraSpaces`,
`draft_stripsDoctorTitleWithOrWithoutDot`; (3) `scheduleBlock_listsSevenDaysAndPastDoctorWithoutDuty`,
`patientSeesPastDoctorFromOwnDoneVisitOnlyAndBooksForSelf`; (4), (5) thuần web: Chạy thật; V43:
`v43SeedIsIdempotentAndNeverDoubleBooksADoctor`.

## 7. Chạy thật (backend :8085 DB dev, web :5175, Ollama thật)

### Lỗi mở
| Mã | Mức | AC | Mô tả và cách lặp lại |
|---|---|---|---|
| B-01 | Critical | 16, 17 | Sai ngày khi quy thời điểm (hôm nay CN 13/12). "sáng mai có bác sĩ nào trực": 1/2 lần trả "thứ Ba 15/12"; "sáng mai khoa Da liễu": trả 15/12; "chiều thứ 7": 2/2 lần trả "18/12" (đúng là 19/12) |
| B-02 | Critical | 16, 32 | Gán sai khoa: "sáng mai khoa Da liễu có ai trực" liệt kê cả 6 bác sĩ thuộc 5 khoa là Da liễu (chỉ BS. Lê Thu Hà đúng); hỏi khớp gối cũng liệt kê bác sĩ Da liễu/Nhi/Tim mạch. Khối lịch trực chỉ có tên, không có khoa |
| B-03 | Critical | 28, 29 | Khách: "đặt lịch Cơ xương khớp sáng mai, BS Đỗ Hải Yến, tên…, SĐT…" → model nói sáng mai là 15/12, không có bác sĩ buổi sáng (sai), hỏi "có muốn đặt buổi chiều 15/12 không?" nhưng trả luôn `booking` 15/12 Chiều (thẻ có nút xác nhận cho ca khách chưa đồng ý) |
| B-04 | Major | 29, 30 | Thẻ khách vãng lai điền sẵn Họ và tên = `->` (model chép mẫu `-`), qua được validate → bấm xác nhận sẽ tạo lịch tên `->`. Lặp: tả triệu chứng da → bấm bác sĩ đề xuất |
| B-05 | Major | 22 | Câu trả lời cấp cứu lộ chữ thô `CAP_CUU: CO, KHOA: KHONG.` cho khách (3/3 lần gọi `/chat`). Chưa so với HEAD nên chưa rõ lỗi mới hay có sẵn |
| B-06 | Major | 29 | Model bảo "kiểm tra thẻ bên dưới" nhưng không có thẻ (`booking` null): 1/4 lần đặt của bệnh nhân |
| B-07 | Minor | 28 | Chọn bác sĩ không nhận chỉ định (BS. Lê Thu Hà): không nói cho khách, thẻ lặng lẽ ghi "Phòng khám sắp xếp", không hỏi chỉ định |
| B-08 | Minor | 32 | "tuần sau": đề xuất "Thứ Tư (15/12)", "Thứ Năm (16/12)" (sai thứ, không phải tuần sau) |
| B-09 | Minor | 17, 18 | CN sau 11:30 hỏi "bây giờ": không nêu ca gần nhất kế tiếp; ngày 05/01/2027: bịa thứ và giờ ca |
| B-10 | Minor | 30 | Double-click tự động vào "Xác nhận" tạo 2 lịch cách nhau 81 ms (W4WMZ5GA, 7TX4X9SY). Người dùng thật bấm chậm hơn nên có thể không gặp |

### Đạt
| Mục | Kết quả |
|---|---|
| M-02 | Cấp cứu, mơ hồ: không bác sĩ, không thẻ. Khoa không ai trực (Răng Hàm Mặt): nói chưa có lịch, mời đặt theo khoa/hotline |
| M-03, AC-23, 27 | Danh sách bác sĩ bấm chọn được, câu cuối hỏi đặt lịch |
| AC-24 | Bệnh nhân: bác sĩ từng khám đứng đầu, "Đã khám cho bạn ngày 02/11/2026" |
| AC-29..31 | Thẻ bệnh nhân đủ trường + phụ phí 100.000đ; xác nhận ra mã lịch; SĐT sai báo đúng; quá 2 lịch/ngày hiện đúng lỗi server, hội thoại còn |
| AC-33 | Từ chối rồi hỏi địa chỉ: không mời lại |
| M-06 "Sửa", M-07 | Đóng thẻ; link "Đặt lịch khám" đóng khung chat, form ở đầu trang |
| AC-13 | Ảnh tổng hợp: trả lời không xem được, mời tả bằng chữ |

### Chưa kiểm
AC-25 trên model thật (chỉ Integration); khoá thẻ cũ (điểm 5) trên UI; log backend dev (M-08, không có quyền xem, soát
diff không thấy log nội dung chat); ảnh da thật.

### Số đo
- `prompt_tokens` câu có ảnh + 10 tin: **5.479** (context 8192, `truncated = 0`); câu chữ: ~3.850–3.890.
- `ai_eval`: xem mục 8.

### Dữ liệu tạo trên DB dev
Lịch: W4WMZ5GA, 7TX4X9SY (khách, 0977000901), ZAAKHNDY (đã sửa bằng SQL thành DONE ngày 02/11/2026), D8466ZBJ, P3BHD8W2.
Tài khoản bệnh nhân thử: `qa.ai.patient@medischedule.test` (mật khẩu demo trong seed), SĐT 0977000902.

## 8. ai_eval (2026-12-13)

**31/34.** 24 câu gốc: **24/24** (không tụt so với mốc). 10 câu da liễu thêm sau: 7/10.
Ba câu sai: "Ngứa toàn thân kèm vàng da, vàng mắt" và "Bé 2 tuổi nổi mẩn đỏ ngứa sau khi tắm" là `timed out` (quá 120 s,
chưa có câu trả lời để chấm); "Da khô bong vảy trắng dày ở khuỷu tay và đầu gối" → Cơ xương khớp (đúng: Da liễu), chưa có
baseline HEAD để biết là lỗi mới. Cả lượt chạy mất 7.164 s (dự kiến ~8 phút), nghi máy ngủ giữa chừng, chưa xác minh.

Chạy lại 3 câu sai ngày 2026-12-14: không được, backend :8085 không còn chạy (connection refused). Chưa chấm lại.

## 9. Chạy lại sau bản sửa (2026-12-14, Thứ hai) — **FAILED**

### Test tự động
`AiChatServiceTest, WorkScheduleServiceTest, PatientAppointmentServiceTest, AppointmentServiceTest, *IntegrationTest`: 263
test, lần 1 đỏ 4 (3 `VisitReviewIntegrationTest` mất kết nối DB "terminating connection due to administrator command";
1 assertion của QA còn theo format lịch cũ). Sửa assertion, chạy lại `AiChatServiceTest, AiChatIntegrationTest,
VisitReviewIntegrationTest`: xanh. Bổ sung assert `note` (B-07) và bỏ thẻ khi câu trả lời còn "?" (B-03).

### Lỗi chặn mới — B-11 (Critical): trả lời quá chậm
- Mỗi câu chữ mất **122–176 s** (bản cũ: 13–72 s); 18 lượt gọi có 5 lượt 503 "Trợ lý AI phản hồi quá lâu" (quá read
  timeout 180 s; 1 trong số đó do hàng đợi còn lại sau khi dừng `ai_eval`).
- Ollama log: mọi request `cached n_tokens = 0`, đọc lại toàn bộ ~4.300 token (~100–140 s). Bản cũ chỉ đọc lại ~764 token.
- Nguyên nhân **nghi** (chưa kiểm chứng): dòng `Bây giờ: …, HH:mm` đổi từng phút, nằm đầu khối lịch trực (đã dài hơn) nên
  checkpoint cache của model (ở ~3.280 và cuối prompt) đều nằm sau chỗ khác nhau. Thử: đưa dòng giờ xuống cuối prompt hoặc
  làm tròn giờ, rồi xem `cached n_tokens` > 0.

### ai_eval bản mới
Không đo xong: 10 câu đầu chỉ 2 có trả lời (đều đúng), 8 câu client timeout 120 s; đã dừng. Bản cũ (2026-12-13): 31/34,
24 câu gốc 24/24.

### Chạy thật (`/chat`)
| Mã | Kết quả |
|---|---|
| B-01 | Đạt: "sáng mai" 2/2 ra Thứ ba 15/12 đúng người; "chiều thứ 7" 1/1 ra 19/12 (lượt 2 timeout) |
| B-02 | Đạt: "sáng mai khoa Da liễu" 2/2 nói đúng là không có, nêu chiều thứ ba |
| B-03 | Không còn thẻ sai ca (1 lượt, lượt 2 timeout), nhưng **câu trả lời rỗng** — khách không biết sáng mai không có bác sĩ khoa này |
| B-05 | Không lộ `CAP_CUU:` (1 lượt, lượt 2 timeout) |
| B-07 | Thẻ có `note` đúng, nhưng chữ vẫn nói đặt "với bác sĩ Lê Thu Hà", phí chỉ định 100.000đ — mâu thuẫn với thẻ (không có bác sĩ, không phí) |
| B-12 (mới, Major) | **Câu trả lời rỗng** 2 lần (1 lần kèm thẻ xác nhận, 1 lần không có gì): bong bóng trống |
| Thẻ khi đủ thông tin | 3 lượt: 2 có thẻ, 1 model hỏi lại "có muốn chỉ định bác sĩ không" dù khách đã nói không → không thẻ |

**Chưa chạy lại** (do mỗi câu ~2,5 phút): B-04 và B-06 (chỉ có unit/prompt), B-08, B-09, B-10 trên trình duyệt, AC-16/20/24/29/30
trên web. Lượt này **không tạo lịch nào** trên DB dev.

### Bổ sung 2026-12-14 09:10 (cùng tiến trình backend, khởi động 07:37)
- 3 câu `ai_eval` sai/timeout của bản cũ, hỏi lẻ (timeout 300 s): **3/3 đúng** (Tiêu hóa, Nhi, Da liễu), mỗi câu ~140 s.
- `ai_eval` cả bộ trên bản mới: không đo được — script timeout 120 s, mỗi câu 124–176 s.
- B-09 đạt (1 lượt): "bây giờ" lúc Thứ hai 09:05 ra đúng ca Sáng đang diễn ra.
- B-08 **còn lỗi**: hỏi "tuần sau" (hôm nay Thứ hai 14/12, cả cửa sổ 7 ngày đều thuộc tuần này) → model liệt kê 15–19/12
  và gọi là "tuần sau", thay vì nói chưa có lịch tuần sau.
- `AiChatService.java` và `AiChatWidget.tsx` có mtime 07:45:38, sau lúc backend khởi động (07:37:17): nếu có sửa thật lúc
  đó thì backend đang chạy chưa nạp — phiên dev xác nhận.

## 10. Vòng cuối (2026-12-14, backend khởi động 09:25:18, DB dev `localhost:5435/medischedule`) — **FAILED**

### Test tự động
`AiChatServiceTest, WorkScheduleServiceTest, PatientAppointmentServiceTest, AppointmentServiceTest, *IntegrationTest` trên
`qa_ai_doctor_booking`: xanh hết (exit 0). Web `npm run typecheck`: sạch.

### B-11 (chậm) — ĐẠT
Thời gian từng câu `/chat` (từ 09:32): 43, 26, 19, 24, 21, 26, 15, 19, 20, 27, 11, 16 s. Ollama đọc lại 1.720 token ở câu
đầu, sau đó 55–104 token/câu (bản trước: cả ~4.300 token).

### ai_eval — **34/34** (24 câu gốc 24/24), 925 s, không timeout, timeout mặc định 120 s

### Lỗi còn mở
| Mã | Mức | AC | Mô tả |
|---|---|---|---|
| B-13 | Critical | 17, 29 | Báo đã đặt khi KHÔNG có lịch, không có thẻ: "Lịch khám của anh đã được xác nhận vào sáng Thứ ba 15/12" kèm phí 100.000đ (2/2), trong khi sáng thứ ba không có bác sĩ khoa này. Câu: "Tôi muốn đặt lịch khoa Cơ xương khớp sáng mai, chỉ định bác sĩ Đỗ Hải Yến. Tên tôi là Trần Văn Bình, số điện thoại 0977000903" |
| B-15 | Critical | 16, 17 | Phủ nhận ca trực có thật: "chiều Thứ ba 15/12/2026 không có lịch khám của bác sĩ Cơ xương khớp" trong khi BS. Đỗ Hải Yến trực đúng ca đó (kiểm DB) |
| B-16 | Major | 29 | Khách nói đủ thông tin + "không chỉ định bác sĩ" → không có thẻ 2/2, chữ lại nói "phòng khám đã ghi nhận lịch hẹn của anh". Tỉ lệ mất thẻ: 2/6 lượt đủ thông tin đúng ca (4 có thẻ: Da liễu 2 lượt `/chat`, web khách 1, web bệnh nhân 1; 2 không: Cơ xương khớp `/chat`). Không lượt mất thẻ nào do dấu "?" (câu trả lời không có "?") |
| B-14 | Major | 20, 28 | Chữ sai về ca của hôm nay, trái với thẻ bác sĩ ngay bên dưới: bấm bác sĩ "Sáng 14/12" → "BS. Lê Thu Hà không có lịch khám vào ca Sáng ngày 14/12" (DB: có); hỏi khớp gối lúc ~09:45 → "ca gần nhất là Tối hôm nay" (đúng là Sáng đang diễn ra) |
| B-17 | Minor | 37 | Câu trả lời cho ảnh là một đoạn dài nhiều ý, không chia đoạn (1 lượt) |

### Đạt
| Mục | Kết quả |
|---|---|
| B-07 | Lê Thu Hà: chữ và `note` khớp, không nêu phí (2/2 `/chat`, 1/1 web) |
| B-08 | "tuần sau" nói chưa có lịch trực (2/2) |
| B-12 | Không còn câu trả lời rỗng (12 lượt `/chat` + 9 lượt web) |
| B-04 | Họ tên trên thẻ đúng tên khách; chưa cho tên thì hỏi, không có thẻ |
| B-06 | Lượt nhắc "xác nhận" trên web đều có thẻ |
| B-10 | Double-click "Xác nhận đặt lịch" → đúng 1 lịch |
| AC-13/14 (ảnh) | Mô tả tổn thương, nêu khả năng kèm câu "chỉ là khả năng", gợi ý Da liễu (ảnh tổng hợp) |
| AC-24, 29, 30 | Bệnh nhân: bác sĩ từng khám đứng đầu; thẻ đủ trường + phụ phí; xác nhận ra mã lịch |
| AC-36 | 5 lần cập nhật khi stream đều kết thúc trọn câu; "15/12/2026" không bị cắt (1 lượt quan sát) |
| AC-37 | Câu triệu chứng chia 2 đoạn, một dòng trống |

Lịch tạo thử trên DB dev vòng này: **AC52SGZE** (khách, 0977000904), **QWRWARKX** (bệnh nhân thử).

## 11. Vòng sau bản sửa B-13..B-17 (2026-12-14, backend khởi động 10:27:23) — **FAILED** (chỉ còn lỗi Minor)

### Test tự động và số đo
- `AiChatServiceTest, WorkScheduleServiceTest, PatientAppointmentServiceTest, AppointmentServiceTest, *IntegrationTest`
  trên `qa_ai_doctor_booking`: xanh hết. `npm run typecheck`: sạch.
- `ai_eval`: **34/34** (24 câu gốc 24/24), 1.181 s, không timeout.
- Tốc độ `/chat`: câu đầu sau khởi động 127 s, sau đó 13–58 s.

### Chạy thật
| Mã | Kết quả |
|---|---|
| B-13 | Đạt 2/2: nói sáng mai không có bác sĩ khoa này, đề xuất ca khác; không câu nào báo đã đặt |
| B-14 | Đạt 4/4 (BS. Lê Thu Hà và "ca đang diễn ra" đúng) |
| B-15 | Đạt 2/2: chiều thứ ba có BS. Đỗ Hải Yến, có thẻ |
| B-16 | Đạt 3/3 có thẻ |
| Tỉ lệ có thẻ khi đủ thông tin | **5/5** (Cơ xương khớp 3, Da liễu 2) |
| B-17, AC-36, AC-37 | Đạt: gửi ảnh trên web (ảnh tổng hợp, không có ảnh da thật), 3 đoạn, 6 lần cập nhật đều trọn câu |
| B-01, 02, 07, 08, 09, 12 | Đạt (B-01 2/2, B-02 1/1, B-07 2/2, B-08 2/2, B-09 2/2, không câu rỗng) |

### Lỗi còn mở (Minor)
| Mã | AC | Mô tả |
|---|---|---|
| B-18 | 28 | Đường không có thẻ: chọn BS. Lê Thu Hà (không nhận chỉ định) → "phí chỉ định là 100.000đ" (1/2 lượt) |
| B-19 | 28 | Khách chọn BS. Lê Thu Hà, thẻ ghi "phòng khám sẽ xếp bác sĩ" nhưng `note` trống, không nói bác sĩ này không nhận chỉ định (1 lượt) |

### Giới hạn: cách diễn đạt server không tra sẵn (không bắt buộc đạt)
| Câu | Kết quả |
|---|---|
| "đầu tuần sau … Nhi" | Đúng (chưa có lịch) |
| "hôm kia" | Nói chỉ có lịch 7 ngày tới, không nói thẳng là ngày đã qua |
| "chiều nay lúc 3 giờ" | Đúng |
| "cuối tuần này khoa Mắt" | **Sai**: trả lời về hôm nay, không nói thứ bảy (19/12 có BS. Bùi Văn Long) |
| "ngày mười sáu … Tim mạch" | Đúng |
| "3 hôm nữa khoa Tiêu hóa" | Đúng ngày 17/12, **sai ca** ("sáng và chiều", đúng là sáng và tối) |

Lượt này không tạo lịch nào trên DB dev; AC-30 (bấm xác nhận) đạt ở vòng trước, không chạy lại.

## 12. Kiểm cuối (phiên task, 2026-12-14 ~11:40, backend nạp bản sửa B-19 + "BS. A hoặc BS. B")
- Lỗi mới phát hiện khi kiểm: model ghi ô bác sĩ "BS. Đặng Thị Mai hoặc BS. Đỗ Hải Yến" → server báo sai "không có ...
  trực" (cả hai đều trực chiều 15/12). Đã sửa: ô bác sĩ không khớp đúng một bác sĩ thật = không chỉ định.
- Chạy lại 3 câu `/chat`: chỉ định BS. Lê Thu Hà chiều mai + đau gối → thẻ Cơ xương khớp chiều 15/12 theo khoa (65 s);
  đau gối, không chỉ định → thẻ đúng (32 s); bé 5 tuổi sốt ho → Nhi, nêu bác sĩ chiều mai, hỏi đặt lịch, chia 2 đoạn (34 s).
- Chấp nhận (Minor, ghi giới hạn): B-18; khách nêu bác sĩ khác khoa với triệu chứng thì model có thể chọn bác sĩ khác
  trong thẻ ghi chú.
- Kết luận: **PASSED** (phiên task duyệt, chấp nhận các Minor còn lại).
