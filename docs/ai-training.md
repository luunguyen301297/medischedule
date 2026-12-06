# Huấn luyện thêm cho trợ lý AI

Trợ lý AI ở trang chủ chạy model `gemma4:e4b` bằng Ollama (Docker, CPU). Model **không tự học** từ câu hỏi của khách:
trọng số cố định, mỗi câu trả lời chỉ dựa vào những gì được đưa vào prompt. "Dạy" AI có ba mức, từ rẻ đến đắt. Với
trợ lý này, mức 1 gần như luôn đủ; chỉ lên mức sau khi bộ đo (`scripts/ai_eval.py`) cho thấy mức trước không đạt.

| Mức | Thay đổi gì | Ai làm | Công sức | Khi nào dùng |
|---|---|---|---|---|
| 1. Sửa dữ liệu đưa vào prompt | File hướng dẫn, dữ liệu DB, quy tắc prompt | Bác sĩ / admin / dev | Vài phút | Mặc định |
| 2. Kho kiến thức (RAG) | Thêm tài liệu dài, AI tự tìm đoạn liên quan | Dev | Vài ngày | Tài liệu quá dài cho prompt |
| 3. Fine-tune | Huấn luyện lại trọng số model | Dev + bác sĩ duyệt dữ liệu | Vài tuần | Mức 1–2 không đạt |

## Mức 1 — sửa dữ liệu đưa vào prompt (không cần training)

| Muốn AI... | Sửa ở đâu | Hiệu lực |
|---|---|---|
| Chọn khoa đúng hơn, thêm triệu chứng, đổi mức độ khẩn, khi nào hỏi lại | `backend/src/main/resources/ai/symptom-guide.md` (Markdown thường) | Khởi động lại backend |
| Xem ảnh da tốt hơn: khung trả lời, câu mẫu, thuật ngữ, bảng hình ảnh → khả năng thường gặp | `backend/src/main/resources/ai/image-guide.md` (chỉ gửi kèm khi khách có ảnh) | Khởi động lại backend |
| Biết giá, bác sĩ, giờ làm việc, địa chỉ mới | Trang quản trị: bảng giá, nhân sự, `/admin/homepage` | Ngay (đọc DB mỗi câu hỏi) |
| Đổi giọng văn, độ dài, quy tắc chung | `systemPrompt` trong `backend/src/main/java/vn/medischedule/ai/service/AiChatService.java` | Khởi động lại backend |
| Bắt thêm dấu hiệu cấp cứu chắc chắn, không phụ thuộc model | `RED_FLAGS` trong cùng file (viết không dấu) | Khởi động lại backend |

Quy trình mỗi lần sửa:

1. Gặp câu AI trả lời sai → thêm câu đó vào `CASES` trong `scripts/ai_eval.py` (câu hỏi, khoa mong đợi, có cấp cứu không).
2. Sửa hướng dẫn / prompt.
3. Khởi động lại backend, chạy `python scripts/ai_eval.py` (cần backend :8085 và Ollama). Câu mới phải đúng, câu cũ
   không được sai đi. Model có tính ngẫu nhiên: lệch 1–2 câu giữa các lần chạy là bình thường, chạy lại để chắc.

Giới hạn: prompt càng dài thì câu đầu sau khi khởi động càng chậm (CPU phải đọc lại cả prompt). Ollama được cấu hình
đọc tối đa 8.192 token (`OLLAMA_CONTEXT_LENGTH` trong `docker-compose.yml`), gồm prompt, ảnh và lịch sử chat; câu có
ảnh hiện dùng khoảng 3.700 token. Dài hơn nữa thì chuyển sang mức 2.

## Mức 2 — kho kiến thức (RAG)

Dùng khi có nhiều tài liệu: hàng trăm câu hỏi thường gặp, quy trình khám, bảng giá xét nghiệm, hướng dẫn trước khi khám.

- Chia tài liệu thành đoạn nhỏ, lưu kèm vector vào Postgres (extension `pgvector`). Mỗi câu hỏi tìm vài đoạn gần nghĩa
  nhất rồi mới đưa vào prompt.
- Cần thêm: một model tạo vector chạy trong Ollama (pull như `gemma4:e4b`), bảng mới qua migration Flyway, trang
  admin nhập tài liệu.
- Quy mô một feature (Flow C / Full pipeline). Model vẫn không bị train lại.

## Mức 3 — fine-tune (huấn luyện lại trọng số)

Dùng khi mức 1–2 không đủ, ví dụ muốn văn phong riêng hoặc thạo một chuyên môn hẹp.

- **Ở đâu:** không làm được trên máy CPU. Cần GPU khoảng 16–24 GB VRAM: Google Colab / Kaggle (có gói GPU miễn phí, giới
  hạn giờ) hoặc thuê RunPod, Vast.ai, cloud.
- **Công cụ:** LoRA bằng Unsloth, Hugging Face TRL hoặc LLaMA-Factory. Gemma 4 mới, kiểm tra công cụ đã hỗ trợ chưa.
- **Dữ liệu:** vài trăm đến vài nghìn cặp hỏi–đáp mẫu, **bác sĩ đã duyệt**. Dữ liệu kém thì model kém đi.
- **Đưa về dự án:** xuất file GGUF → `ollama create medischedule-gemma -f Modelfile` → đặt `OLLAMA_MODEL=medischedule-gemma`
  trong `.env` → chạy `scripts/ai_eval.py` so với model gốc.
- **Rủi ro:** tốn công chuẩn bị dữ liệu nhất; giá / bác sĩ thay đổi thì không train lại được (vẫn phải dùng mức 1);
  model có thể quên kỹ năng cũ.
- **Quyền riêng tư:** câu hỏi và ảnh của bệnh nhân là dữ liệu sức khoẻ nhạy cảm (Nghị định 13/2023). Không đưa lên
  Colab / cloud khi chưa có đồng ý và chưa ẩn danh; ưu tiên dữ liệu tự soạn.

## Thu thập dữ liệu thật

Muốn biết khách hay hỏi gì và AI sai ở đâu, cần lưu câu hỏi (hiện chưa lưu): có dòng xin đồng ý trong khung chat, tự xoá
sau một thời gian, chỉ người có quyền xem. Câu sai thành dữ liệu cho mức 1 (thêm vào hướng dẫn và bộ đo), về sau cho
mức 3.

## Chuyên khoa da liễu

- **Văn bản (mức 1):** mục "Da liễu chi tiết" trong `symptom-guide.md` — nhóm triệu chứng, dấu hiệu cần khám sớm / cấp
  cứu, ca dễ nhầm với khoa khác. Bộ đo có nhóm câu da liễu riêng.
- **Ảnh:** model `gemma4:e4b` đọc được ảnh. Hướng dẫn xem ảnh ở `ai/image-guide.md`: AI mô tả, nêu 2–3 khả năng thường
  gặp kèm câu "chỉ là khả năng, bác sĩ cần khám để kết luận", hỏi thêm, dặn chăm sóc không dùng thuốc; không khẳng định
  bệnh, không kê thuốc. Thử nhanh bằng ảnh thật trước/sau khi sửa. Bác sĩ
  da liễu phải xem lại. DB đã có bảng `ai_analysis` (ảnh ở MinIO, cột đồng ý xử lý dữ liệu, bác sĩ duyệt) cho phần này.
  Muốn AI nhận diện tổn thương da tốt hơn mức mô tả chung thì cần mức 3 với bộ ảnh đã được bác sĩ gán nhãn, hoặc một
  model phân loại ảnh da riêng.
