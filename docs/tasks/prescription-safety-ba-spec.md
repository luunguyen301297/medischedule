# BA SPEC: Rà soát đơn thuốc trước khi ký và nhắc uống thuốc theo bữa ăn

- **Trạng thái:** Đã phê duyệt (2026-12-24)
- **Độ phức tạp:** Lớn
- **Domain:** Kê đơn & dược (mở rộng `doctor-core-ba-spec.md` D2, `pharmacy-ba-spec.md`, `patient-ai-assistant-ba-spec.md`)

## 1. Tổng quan & Mục tiêu

Hiện đơn thuốc chỉ được so chữ với ghi chú dị ứng và tìm trùng hoạt chất trong đơn. Tương tác thuốc, dị ứng chéo cùng
nhóm và liều vượt ngưỡng không ai kiểm sau khi bác sĩ kê. Tính năng này thêm hai lớp rà soát trước khi ký:

1. **Quy tắc cố định:** chạy ngay, luôn cho cùng kết quả, không phụ thuộc AI.
2. **AI soát thêm:** chạy ngầm khi lưu nháp, tìm điều quy tắc chưa có (chống chỉ định theo tuổi, chẩn đoán, tiền sử).

Kèm theo đó, lời nhắc uống thuốc nói rõ thuốc nào, trước hay sau ăn bao lâu, và tự tính giờ theo bữa ăn của bệnh nhân.

AI và quy tắc chỉ hỗ trợ. Bác sĩ vẫn là người quyết định và chịu trách nhiệm về đơn; không có cảnh báo không có nghĩa là
đơn an toàn, và giao diện phải nói đúng như vậy.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là bác sĩ, tôi muốn được cảnh báo ngay khi đơn có tương tác, dị ứng chéo hoặc quá liều, để sửa trước khi ký.
- **US-02:** Với vai trò là bác sĩ, tôi muốn AI soát lại đơn theo tình trạng bệnh nhân, để có thêm một lượt kiểm khi không có người review.
- **US-03:** Với vai trò là dược sĩ, tôi muốn thấy cảnh báo và lý do bác sĩ vẫn kê, để hỏi lại bác sĩ trước khi cấp thuốc.
- **US-04:** Với vai trò là bác sĩ, tôi muốn ghi rõ buổi uống và cách uống theo bữa ăn cho từng thuốc, để bệnh nhân dùng đúng.
- **US-05:** Với vai trò là bệnh nhân, tôi muốn được nhắc đúng giờ theo bữa ăn của mình, kèm tên thuốc và cách uống, để không uống sai.

## 3. Tiêu chí nghiệm thu (BDD)

### Quy tắc cố định (US-01)

- **AC-01 (Tương tác trong đơn):** Với điều kiện đơn có hai thuốc nằm trong bảng tương tác, khi bác sĩ lưu nháp, thì hiện cảnh báo nêu tên hai thuốc và hậu quả.
- **AC-02 (Tương tác với thuốc đang dùng):** Với điều kiện bệnh nhân còn trong đợt dùng một thuốc đã cấp ở lượt khám trước, khi thuốc mới tương tác hoặc trùng hoạt chất với thuốc đó, thì có cảnh báo ghi rõ đó là thuốc đang dùng từ đơn cũ.
- **AC-03 (Dị ứng chéo):** Với điều kiện ghi chú dị ứng nêu một nhóm thuốc hoặc một thuốc trong nhóm (ví dụ "Penicillin"), khi kê thuốc cùng nhóm (ví dụ Amoxicillin), thì có cảnh báo dị ứng dù hai tên không giống nhau.
- **AC-04 (Quá liều):** Với điều kiện hoạt chất có ngưỡng liều tối đa mỗi ngày và tên thuốc có hàm lượng mg, khi số lượng chia số ngày nhân hàm lượng vượt ngưỡng, thì có cảnh báo nêu liều tính được và ngưỡng. Không đọc được hàm lượng thì không cảnh báo.
- **AC-05 (Hồi quy):** Với điều kiện đơn có dị ứng so chữ hoặc trùng hoạt chất, khi lưu nháp, thì cảnh báo hiện có vẫn hoạt động như cũ.
- **AC-06 (Thuốc thay thế):** Với điều kiện dược sĩ đề xuất thuốc thay thế, khi bác sĩ duyệt mà thuốc mới gây cảnh báo với các thuốc còn lại, dị ứng hoặc quá liều, thì bắt buộc nhập ghi chú mới duyệt được.

### AI soát thêm (US-02)

- **AC-07 (Chạy ngầm):** Với điều kiện đơn nháp có thuốc, khi lưu nháp, thì việc lưu trả về ngay, AI chạy ngầm và màn hình hiện "AI đang soát đơn"; có kết quả thì tự cập nhật.
- **AC-08 (Có phát hiện):** Với điều kiện AI nêu vấn đề, khi có kết quả, thì mỗi vấn đề hiện tên thuốc và lý do, gắn nhãn "AI gợi ý" để phân biệt với quy tắc cố định.
- **AC-09 (Không phát hiện):** Với điều kiện AI soát xong và không nêu vấn đề, khi hiển thị, thì ghi "AI không phát hiện thêm vấn đề", kèm nhắc bác sĩ vẫn cần tự kiểm tra; không ghi "an toàn".
- **AC-10 (Đơn đã đổi):** Với điều kiện đơn hoặc ghi chú dị ứng đổi sau khi AI bắt đầu soát, khi kết quả cũ trả về, thì không dùng cho đơn mới; đơn mới được soát lại. Lưu lại đơn y hệt thì không soát lại.
- **AC-11 (AI lỗi):** Với điều kiện AI tắt, quá thời gian hoặc trả kết quả không đọc được, khi hiển thị, thì ghi "AI chưa soát được đơn" kèm nút "Soát lại"; không hiện như đã soát xong.
- **AC-12 (Riêng tư):** Với điều kiện gửi đơn cho AI, khi tạo nội dung gửi, thì chỉ có tuổi, giới tính, dị ứng, chẩn đoán, tiền sử và thuốc; không có họ tên, SĐT, CCCD, địa chỉ, mã bệnh nhân.

### Chặn ký và lưu vết (US-01, US-02, US-03)

- **AC-13 (Chặn ký):** Với điều kiện đơn có cảnh báo từ quy tắc hoặc AI, khi ký mà chưa nhập lý do, thì hệ thống từ chối, kể cả khi gọi thẳng API; nhập lý do thì ký được.
- **AC-14 (AI chưa xong):** Với điều kiện AI đang soát hoặc bị lỗi, khi bác sĩ ký, thì hệ thống yêu cầu xác nhận "ký khi AI chưa soát"; xác nhận thì ký được nhưng quy tắc cố định vẫn chặn như AC-13.
- **AC-15 (Lưu vết):** Với điều kiện đơn được ký, khi xem lại, thì thấy đúng các cảnh báo tại lúc ký, lý do của bác sĩ và AI đã soát hay chưa; sửa bảng quy tắc sau này không làm đổi nội dung đã lưu.
- **AC-16 (Dược sĩ thấy):** Với điều kiện dược sĩ mở đơn chờ cấp, khi đơn có cảnh báo hoặc AI chưa soát, thì thấy cảnh báo, lý do của bác sĩ và nhãn "AI chưa soát". Việc cấp thuốc không bị chặn thêm.
- **AC-17 (AI xong sau khi ký):** Với điều kiện đơn ký lúc AI đang soát, khi AI trả về phát hiện, thì bác sĩ và dược sĩ thấy phát hiện đó trong đơn, ghi rõ "AI phát hiện sau khi ký".
- **AC-18 (Phân quyền):** Với điều kiện người dùng không phải bác sĩ phụ trách lượt khám, khi xem hoặc yêu cầu soát lại, thì bị từ chối; bệnh nhân không thấy cảnh báo nội bộ này.

### Cách uống theo bữa ăn (US-04)

- **AC-19 (Bác sĩ ghi cách uống):** Với điều kiện đơn nháp, khi bác sĩ chọn buổi (sáng, trưa, tối, trước khi ngủ) và cách uống (trước ăn, trong bữa ăn, sau ăn, không phụ thuộc bữa ăn) kèm số phút 0–120, thì thông tin được lưu theo từng thuốc, giữ lại khi sao chép đơn cũ và hiện ở đơn của bác sĩ, dược sĩ, bệnh nhân.
- **AC-20 (Gợi ý sẵn):** Với điều kiện thuốc có hướng dẫn trong bảng quy tắc (ví dụ Omeprazol trước ăn 30 phút), khi bác sĩ thêm thuốc, thì cách uống được điền sẵn và bác sĩ sửa được. Thuốc không có trong bảng thì để trống, bác sĩ tự chọn.
- **AC-21 (Đơn cũ):** Với điều kiện đơn kê trước tính năng này không có cách uống dạng cấu trúc, khi xem hoặc nhắc, thì hoạt động như hiện nay; hệ thống không đoán từ phần liều dạng chữ.

### Nhắc uống thuốc (US-05)

- **AC-28 (Menu riêng):** Với điều kiện bệnh nhân đăng nhập, khi mở khu bệnh nhân trên máy tính hoặc điện thoại, thì có mục "Nhắc uống thuốc" ngay cạnh "Trợ lý y tế"; giờ ăn và giờ nhắc của từng thuốc nằm ở trang này. Phần nhắc thuốc trong trang hồ sơ y tế được chuyển hẳn sang đây, không để hai nơi. Bấm thông báo nhắc thuốc thì mở trang này.
- **AC-22 (Giờ ăn):** Với điều kiện bệnh nhân đăng nhập, khi đặt giờ ăn sáng, trưa, tối và giờ ngủ, thì được lưu; chưa đặt thì dùng 07:00, 12:00, 19:00, 22:00. Giờ phải tăng dần trong ngày.
- **AC-23 (Giờ gợi ý):** Với điều kiện thuốc có buổi và cách uống, khi mở trang "Nhắc uống thuốc", thì thấy giờ gợi ý tính từ giờ ăn (trước ăn 30 phút với bữa sáng 07:00 thành 06:30) và bấm một lần để bật. Hệ thống không tự bật nhắc khi bệnh nhân chưa bấm.
- **AC-24 (Đổi giờ ăn):** Với điều kiện đã bật nhắc rồi đổi giờ ăn, khi lưu, thì giờ nhắc cũ giữ nguyên và hiện giờ gợi ý mới để bệnh nhân bấm dùng.
- **AC-25 (Nội dung nhắc):** Với điều kiện tới giờ nhắc, khi gửi thông báo, thì nội dung có tên thuốc (thuốc thay thế nếu đã duyệt) và cách uống, ví dụ "Uống Omeprazol 20mg trước bữa sáng 30 phút". Giờ do bệnh nhân tự chọn khác giờ gợi ý thì chỉ nêu tên thuốc và cách uống, không nêu buổi.
- **AC-26 (Nhắc lại):** Với điều kiện bệnh nhân chọn nhắc lại sau 15 phút hoặc 1 giờ, khi tới giờ, thì lời nhắc lại cũng có tên thuốc và cách uống.
- **AC-27 (Hồi quy):** Với điều kiện các quy định hiện có về hết đợt thuốc, chống gửi trùng, đã uống và tắt nhắc, khi dùng tính năng mới, thì không thay đổi.

## 4. Ảnh hưởng liên Capability

- **Capability đang sửa:** `pharmacy` (kê đơn, cấp thuốc, nhắc thuốc).
- **Có thể bị ảnh hưởng:** `emr` (màn khám, hoàn tất khám cần đơn đã ký), `ai` (dùng chung model với chat nên lúc AI soát đơn, chat có thể trả lời chậm hơn), `notification` (nội dung nhắc thuốc), khu bệnh nhân (đơn thuốc, hồ sơ y tế).
- **Blast radius code-level:** `DoctorPrescriptionService` (`saveDraft`, `copyFromOld`, `signPrescription`, `decideSubstitution`, `checkSafety`), `DoctorEmrService.visitWorkspace`, `PharmacyService.detail`, `PrescriptionService`, `MedicationReminderService`; web: `PrescriptionPanel`, `prescriptionSafety.ts`, `PharmacyPage`, `MedicalProfilePage`, `RecordPage`, `RecordSummaryTabs`.
- **Kiểm thử hồi quy:** kê, ký, sao chép đơn; duyệt thay thế; cấp thuốc; hoàn tất khám; đặt và nhận nhắc thuốc.

## 5. Giả định

- **GĐ-01:** Bảng quy tắc ban đầu do AI soạn từ kiến thức dược phổ biến, tập trung vào thuốc có trong danh mục và các cặp nguy hiểm hay gặp. **Dược sĩ hoặc bác sĩ của phòng khám phải duyệt nội dung trước khi dùng thật** (user đã đồng ý cách này, 2026-12-24) — áp dụng AC-01, AC-03, AC-04, AC-20.
- **GĐ-02:** Bảng quy tắc nằm trong một file của hệ thống, sửa bằng cách cập nhật phần mềm; chưa có màn hình quản trị — áp dụng AC-01..AC-04. Nếu cần tự sửa trên web thì là task riêng.
- **GĐ-03:** Dùng model AI chạy trong hệ thống như chat hiện nay, dữ liệu bệnh nhân không gửi ra ngoài — áp dụng AC-07..AC-12.
- **GĐ-04:** Thông báo nhắc thuốc trong ứng dụng hiện tên thuốc, thay cho câu chung "Đến giờ uống thuốc" — áp dụng AC-25. User đã chọn hiện tên (2026-12-24).
- **GĐ-05:** Ngưỡng liều chỉ tính cho người lớn; dưới 18 tuổi quy tắc ghi rõ chưa kiểm liều trẻ em và để AI, bác sĩ xem — áp dụng AC-04.
- **GĐ-06:** Đang mang thai, suy gan, suy thận không có ô dữ liệu riêng; chỉ AI xét nếu bác sĩ ghi trong tiền sử hoặc chẩn đoán đã lưu — áp dụng AC-08.

## 6. Kết quả kiểm thử (2026-12-24)

Chạy thật trên DB tạm `qa_*` với model AI thật (`gemma4:e4b`, CPU), cộng với test tự động.

| AC | Cách kiểm | Kết quả |
|---|---|---|
| AC-01, 03, 04 | `DrugRulesTest` | Pass |
| AC-02 | `DrugRulesTest`; chạy thật: Clarithromycin với Atorvastatin của đơn trước | Pass |
| AC-05, 06 | `DoctorPrescriptionServiceTest`, `DoctorCoreIntegrationTest` | Pass |
| AC-07, 08, 09 | Chạy thật: lưu 0,1–0,4 giây, AI trả lời 15–43 giây, màn hình tự cập nhật; đơn Paracetamol trả rỗng (câu chữ AC-09 chỉ đọc code) | Pass |
| AC-10, 11, 12 | `PrescriptionReviewerTest`, `DoctorPrescriptionServiceTest`, `DoctorCoreIntegrationTest` | Pass |
| AC-13, 14, 15 | Unit, tích hợp và chạy thật (ký khi đơn vừa đổi bị chặn, hiện cảnh báo mới, giữ lý do) | Pass |
| AC-16 | Chạy thật màn dược sĩ (cảnh báo, lý do); nhãn "AI chưa soát" chỉ kiểm qua API | Pass |
| AC-17 | `DoctorCoreIntegrationTest` (AI xong sau khi ký, dược sĩ thấy qua API) | Pass |
| AC-18 | Tích hợp (bác sĩ khác 403) và chạy thật (bệnh nhân 403, hồ sơ không có cảnh báo) | Pass |
| AC-19, 20 | Chạy thật: bác sĩ, dược sĩ, dữ liệu trả cho bệnh nhân; sao chép đơn cũ chỉ đọc code | Pass |
| AC-21 | `MedicationReminderServiceTest` | Pass |
| AC-22, 23, 24 | `MedicationReminderIntegrationTest`; chạy thật bấm bật nhắc | Pass |
| AC-25, 26, 27 | `MedicationReminderIntegrationTest`, `MedicationReminderServiceTest`; chạy thật nhận thông báo | Pass |
| AC-28 | Chạy thật máy tính và điện thoại (375px) | Pass |

**Lỗi có sẵn đã sửa trong task này:** lưu giờ nhắc thuốc luôn lỗi 500 trên Postgres thật (sai kiểu ngày giờ trong `PrescriptionItemRepository`), nên nhắc thuốc trước đây chưa hoạt động.

**Giới hạn:** AI chỉ bổ sung, có thể bỏ sót. Bảng `drug-rules.json` là bản nháp, chờ dược sĩ / bác sĩ duyệt (GĐ-01).
