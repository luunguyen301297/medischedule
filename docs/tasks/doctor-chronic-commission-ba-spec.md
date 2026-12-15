# BA SPEC: Khu Bác sĩ — Lô 3 (Giám sát bệnh nhân mạn tính `D6` & Thu nhập, hoa hồng `D7`)

- **Trạng thái:** Đã phê duyệt (Status: Approved)
- **Độ phức tạp:** Trung bình
- **Domain:** Theo dõi sau khám & Hoa hồng Bác sĩ (`D6`, `D7`)

## 1. Tổng quan & Mục tiêu

Sau Lô 1 (`doctor-core`) và Lô 2 (`doctor-auth-schedule`), bác sĩ đã có đầy đủ công cụ khám bệnh, kê đơn, tra cứu EMR, bảo mật 2FA và quản lý lịch trực. Lô 3 hoàn thiện 2 phân hệ cuối cùng của vai trò Bác sĩ:

1. **Giám sát bệnh nhân mạn tính (`D6`):**
   - Xem danh sách bệnh nhân có kế hoạch theo dõi mạn tính (`CarePlan`) do bác sĩ phụ trách (lọc theo trạng thái `ACTIVE` / `ENDED`, ưu tiên hiển thị bệnh nhân có cảnh báo vượt ngưỡng chưa xử lý).
   - Xem biểu đồ diễn biến các chỉ số theo thời gian (`BP_SYS`, `BP_DIA`, `GLUCOSE`, `WEIGHT`) kèm đường ngưỡng cảnh báo (`warn`) và nguy hiểm (`critical`), đồng thời bác sĩ có thể ghi nhận thêm chỉ số đo mới trực tiếp cho bệnh nhân đang theo dõi.
   - Xử lý cảnh báo vượt ngưỡng (`WARNING` / `CRITICAL`): ghi nhận thời điểm xử lý (`alert_handled_at`), hình thức xử lý (`Liên hệ tư vấn` / `Hẹn tái khám`) và ghi chú của bác sĩ.
   - Điều chỉnh kế hoạch & ngưỡng theo dõi (`thresholds`, `reminderTimes`, hoặc kết thúc kế hoạch `ENDED`).

2. **Xem thu nhập, hoa hồng & thưởng (`D7`):**
   - Bác sĩ chỉ xem được số liệu thu nhập, hoa hồng & thưởng của **chính mình** theo từng tháng.
   - Với tháng chưa chốt (`DRAFT` hoặc chưa có bản ghi), hệ thống tự động tổng hợp dự kiến từ các lượt khám `DONE` trong tháng của bác sĩ theo `CommissionPolicy` hiệu lực; với tháng đã chốt (`LOCKED`), hiển thị chỉ đọc đúng số liệu đã chốt.
   - Xem chi tiết từng lượt khám cấu thành thu nhập (ngày khám, mã lịch, bệnh nhân, dịch vụ/phí khám, chỉ định đích danh, chính sách áp dụng và hoa hồng từng lượt).
   - Gửi yêu cầu đối soát (`dispute_status = OPEN`, kèm `dispute_note`) khi phát hiện sai lệch, và xuất bảng kê chuẩn in / CSV để đối chiếu với kế toán.

## 2. Danh sách User Stories

- **US-01 (Danh sách & Cảnh báo bệnh nhân mạn tính — D6):** Với vai trò là bác sĩ, tôi muốn xem danh sách bệnh nhân mạn tính mình đang theo dõi kèm số cảnh báo vượt ngưỡng chưa xử lý, để ưu tiên xử lý kịp thời các ca có chỉ số bất thường.
- **US-02 (Biểu đồ chỉ số & Ghi nhận chỉ số mới — D6):** Với vai trò là bác sĩ, tôi muốn xem biểu đồ biến thiên các chỉ số (`BP_SYS`, `BP_DIA`, `GLUCOSE`, `WEIGHT`) đối chiếu với ngưỡng cảnh báo/nguy hiểm và ghi nhận thêm chỉ số đo khi cần, để đánh giá hiệu quả điều trị dài hạn.
- **US-03 (Xử lý cảnh báo vượt ngưỡng — D6):** Với vai trò là bác sĩ, tôi muốn đánh dấu đã xử lý cảnh báo vượt ngưỡng kèm hình thức (liên hệ tư vấn hoặc hẹn tái khám) và ghi chú, để lưu vết can thiệp y khoa đầy đủ.
- **US-04 (Điều chỉnh kế hoạch & ngưỡng — D6):** Với vai trò là bác sĩ, tôi muốn cập nhật ngưỡng cảnh báo, lịch nhắc đo hoặc kết thúc kế hoạch theo dõi mạn tính, để phác đồ theo dõi bám sát diễn biến thực tế của bệnh nhân.
- **US-05 (Xem bảng thu nhập, hoa hồng & chi tiết lượt khám — D7):** Với vai trò là bác sĩ, tôi muốn xem tổng hợp thu nhập, hoa hồng, thưởng theo tháng của chính mình cùng chi tiết từng lượt khám `DONE` và chính sách áp dụng, để nắm rõ thu nhập minh bạch.
- **US-06 (Gửi yêu cầu đối soát & Xuất bảng kê — D7):** Với vai trò là bác sĩ, tôi muốn gửi yêu cầu đối soát khi thấy số liệu sai lệch và xuất bảng kê thu nhập ra bản in hoặc CSV, để đối chiếu thuận tiện với bộ phận kế toán.

## 3. Tiêu chí nghiệm thu (BDD)

### D6 — Giám sát bệnh nhân mạn tính

- **AC-01 (Luồng chính — Danh sách bệnh nhân đang theo dõi):** Với điều kiện bác sĩ đã đăng nhập vào `/doctor/chronic`, khi mở danh sách kế hoạch theo dõi mạn tính, thì hệ thống hiển thị các bệnh nhân có `CarePlan` thuộc bác sĩ đó (mặc định lọc `ACTIVE`), kèm mã ICD-10, các chỉ số theo dõi, số cảnh báo `WARNING`/`CRITICAL` chưa xử lý và sắp xếp ưu tiên ca có cảnh báo chưa xử lý lên đầu.
- **AC-02 (Luồng chính — Biểu đồ chỉ số & Ghi nhận chỉ số):** Với điều kiện bác sĩ mở chi tiết một `CarePlan` của bệnh nhân, khi chọn chỉ số (`BP_SYS`, `BP_DIA`, `GLUCOSE`, `WEIGHT`) và khoảng thời gian, thì hệ thống hiển thị biểu đồ diễn biến theo thời gian kèm mốc ngưỡng `warn` / `critical`; khi bác sĩ nhập chỉ số đo mới hợp lệ và lưu, thì hệ thống tự động đánh giá mức cảnh báo (`NORMAL` / `WARNING` / `CRITICAL`) theo ngưỡng của `CarePlan` và cập nhật ngay lên biểu đồ.
- **AC-03 (Luồng chính — Xử lý cảnh báo vượt ngưỡng):** Với điều kiện có bản ghi `health_measurement` mang mức `WARNING` hoặc `CRITICAL` chưa xử lý (`alert_handled_at IS NULL`), khi bác sĩ chọn hình thức xử lý (`CONTACTED` — Liên hệ tư vấn / `FOLLOW_UP_BOOKED` — Hẹn tái khám) và nhập ghi chú rồi xác nhận, thì hệ thống lưu `alert_handled_at`, hình thức và ghi chú xử lý, đồng thời giảm số cảnh báo chờ xử lý trên danh sách.
- **AC-04 (Luồng chính & Biên — Điều chỉnh kế hoạch & ngưỡng):** Với điều kiện `CarePlan` đang ở trạng thái `ACTIVE` thuộc bác sĩ hiện tại, khi bác sĩ cập nhật lại ngưỡng `warn`/`critical` (`critical > warn` cho chỉ số tăng, hoặc khác `0`), khung giờ nhắc, hoặc chuyển trạng thái sang `ENDED`, thì hệ thống lưu thay đổi và áp dụng ngưỡng mới cho các lần đo kế tiếp; nếu bác sĩ khác không phụ trách kế hoạch đó thì bị từ chối `403 FORBIDDEN`.

### D7 — Xem thu nhập, hoa hồng & thưởng

- **AC-05 (Luồng chính — Xem bảng thu nhập & chi tiết theo lượt khám của chính mình):** Với điều kiện bác sĩ mở `/doctor/income` và chọn một tháng (mặc định tháng hiện tại), khi tải dữ liệu, thì hệ thống hiển thị chính sách hoa hồng áp dụng (`per_visit_amount`, `consult_percent`, `designation_bonus`), tổng số lượt khám `DONE`, số lượt chỉ định đích danh, tổng hoa hồng/thưởng, trạng thái kỳ (`DRAFT` / `LOCKED`) và danh sách chi tiết từng lượt khám `DONE` của chính bác sĩ đó trong tháng.
- **AC-06 (Bảo mật phạm vi — Chỉ xem số liệu của chính mình):** Với điều kiện bác sĩ A đang đăng nhập, khi gọi API thu nhập của khu bác sĩ (`/api/doctor/income/**`), thì hệ thống chỉ trả dữ liệu của `staff.id` gắn với tài khoản đang đăng nhập; không chấp nhận tham số chọn `doctorId` của bác sĩ khác.
- **AC-07 (Luồng mở rộng — Gửi yêu cầu đối soát):** Với điều kiện bác sĩ đang xem bảng thu nhập của một tháng và phát hiện sai lệch, khi bấm "Gửi yêu cầu đối soát" kèm nội dung `dispute_note` bắt buộc, thì hệ thống lưu bản ghi `doctor_commission` (tạo mới ở trạng thái `DRAFT` nếu tháng đó chưa có dòng trong bảng) với `dispute_status = OPEN` và `dispute_note`; nếu tháng đó đã có yêu cầu `OPEN` thì không cho gửi trùng.
- **AC-08 (Luồng mở rộng — Xuất bảng kê & Kỳ đã chốt chỉ đọc):** Với điều kiện bác sĩ đang xem bảng thu nhập tháng, khi bấm "Xuất bảng kê (CSV)" hoặc "In bảng kê", thì hệ thống xuất đầy đủ thông tin kỳ, chính sách và danh sách chi tiết lượt khám; nếu kỳ đã ở trạng thái `LOCKED` thì hiển thị rõ nhãn "Đã chốt sổ — Chỉ đọc" và không thay đổi số liệu đã chốt.

## 4. Ảnh hưởng liên Capability

- **`aftercare` (`CarePlanService`, `CarePlan`, `HealthMeasurement`):** Mở rộng thêm `HealthMeasurementRepository`, `CarePlanRepository` và các trường xử lý cảnh báo trên `health_measurement` trong `V42`; không ảnh hưởng luồng lập `CarePlan` khi khám ở Lô 1 (`D1`).
- **`commission` & `booking`:** `CommissionService` đọc dữ liệu lượt khám `DONE` từ `booking` (qua provider/service) và `CommissionPolicy` từ `commission` để tổng hợp thu nhập `D7`.
- **Phạm vi kiểm thử hồi quy đề xuất cho QA:** Lập `CarePlan` trong màn khám bệnh `D1` (`/doctor/visits/:id`), danh sách bệnh nhân và đăng nhập khu Bác sĩ.

## 5. Giả định

- **GĐ-01:** Vì màn hình bệnh nhân tự nhập chỉ số (`P6`) và màn hình quản trị cấu hình chính sách hoa hồng (`A5`) chưa triển khai, Lô 3 khởi tạo sẵn 1 `commission_policy` mặc định trong `V42` (ví dụ: `50.000 đ/lượt khám + 10% phí khám/chỉ định + 30.000 đ/lượt chỉ định đích danh`) và dữ liệu mẫu `health_measurement` trong `R__seed_dev_data.sql` (nếu có tài khoản demo) — áp dụng cho `AC-02`, `AC-05`.
- **GĐ-02:** Trong `D6`, bác sĩ có thể ghi nhận thêm chỉ số đo mới cho bệnh nhân đang theo dõi `ACTIVE` để phục vụ kiểm chứng và nhập hộ khi bệnh nhân gọi điện báo chỉ số — áp dụng cho `AC-02`.
