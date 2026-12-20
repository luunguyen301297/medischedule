# CHANGE SPEC (Flow C): Xử lý khách trễ giờ, chuẩn hóa trạng thái màn Lịch hẹn & Tối ưu luồng Lễ tân

- **Trạng thái:** Đã hoàn thành phần 1 & 2 (tạm hoãn hạng mục *Tạo tài khoản cho khách hàng* theo xác nhận của user)
- **Domain:** `admin/booking`, `admin/reception`, `booking`, `billing`

## 1. Mục tiêu & Phạm vi

Hoàn thiện trải nghiệm vận hành cho Lễ tân và chuẩn hóa ranh giới giữa màn **Lịch hẹn (`/admin/booking`)** và màn **Lễ tân (`/admin/reception`)**:

### Hạng mục 1 — Chuẩn hóa trạng thái & thao tác ở màn Lịch hẹn (`/admin/booking`)
1. **Nhãn trạng thái rõ ràng (`web/src/features/admin/booking/api.ts`)**:
   - Đổi nhãn trạng thái `BOOKED` từ `"Đã đặt"` thành **`"Chờ check-in"`**.
   - Bổ sung helper `appointmentStatusBadge`: với lượt `BOOKED` chưa xếp bác sĩ (`doctorUserId == null`), hiển thị **`"Chờ xếp bác sĩ"`** (màu `gold`); khi đã có bác sĩ, hiển thị **`"Chờ check-in"`** (màu `processing`).
2. **Tập trung thao tác Đổi lịch sang màn Lễ tân (`web/src/features/admin/booking/BookingPage.tsx`)**:
   - Bỏ nút **`Đổi lịch`** khỏi màn **Lịch hẹn**; màn này chỉ phục vụ tra cứu, **Đặt lịch hộ** và **Hủy lịch** / **Hủy khám**.
   - Mọi thao tác **Check-in** và **Đổi lịch** thực hiện tập trung tại màn **Lễ tân**.

### Hạng mục 2 — Cảnh báo đỏ & Đổi lịch ngay cho khách trễ (`TodayCheckInTab` & `BookingRescheduleDialog`)
1. **Nhận diện & làm nổi bật khách trễ (`web/src/features/admin/reception/TodayCheckInTab.tsx`, `reception.css`)**:
   - Lượt ở trạng thái `BOOKED` đã quá giờ hẹn `startAt` (hoặc quá `workShiftStart` đối với lịch chưa xếp giờ) được tính là trễ giờ (`getLateInfo`).
   - Tô nền đỏ nhạt + viền trái đỏ (`rcp-row-late`), tô đỏ giờ hẹn (`rcp-time-late`) và gắn nhãn đỏ **`Trễ X phút`** (hoặc **`Quá ca · Trễ ...`** nếu ca đó đã kết thúc).
   - Thanh công cụ bổ sung nút lọc nhanh **`Khách trễ (N)`** (đếm tổng lượt `BOOKED` hôm nay đang trễ và sắp xếp người trễ lâu nhất lên đầu khi bật bộ lọc).
   - Nút đổi lịch trên dòng khách trễ đổi thành nút đỏ nổi bật **`Đổi lịch ngay`**.
2. **Gợi ý sẵn ca & khung giờ khi đổi lịch cho khách trễ (`web/src/features/admin/booking/BookingRescheduleDialog.tsx`)**:
   - Khóa chọn các ca đã kết thúc trong ngày hôm nay (`endedToday`).
   - Tự động chuyển sang ca đang mở kế tiếp trong ngày (hoặc ca đầu tiên ngày mai nếu hôm nay đã hết ca) và tự chọn sẵn khung giờ trống sớm nhất của bác sĩ.

### Hạng mục 3 — Tạo tài khoản cho khách hàng tại quầy
- **Trạng thái:** Đã tách sang và triển khai tại [`reception-create-patient-account-ba-spec.md`](reception-create-patient-account-ba-spec.md).

## 2. Ghi chú các tinh chỉnh liên quan đã áp dụng trong đợt
- **Khách vãng lai & thời lượng khám 10 phút/lượt**:
  - `WalkInDialog.tsx` tự động chọn ca đang mở hiện tại, bỏ danh sách khung giờ cho lễ tân chọn.
  - `V48__slot_minutes_10.sql`, `Specialty.java`, `ClinicCatalogService.java`, `AppointmentService.java` (`nextQueueStartAt`): chỉnh thời lượng khám mặc định sang `10` phút/người và tự đẩy `startAt` của khách vãng lai / check-in không chọn giờ lên các slot kế tiếp theo số người đang chờ/đang khám.
- **Thu phí & BHYT tại Lễ tân**:
  - `InvoiceRepository.java`, `CheckoutBillingService.java`: chặn thu phí (`409 NOT_CHECKED_IN`) và ẩn khỏi danh sách thu phí đối với các lượt chưa check-in (`BOOKED`, `NO_SHOW`, `CANCELLED`).
  - BHYT chỉ gợi ý áp dụng cho dịch vụ cận lâm sàng (`LAB`), không áp dụng cho phí khám thông thường (`CONSULT`) và phụ phí chỉ định (`DESIGNATION_FEE`).

## 3. Kiểm tra đã chạy
- Frontend `typecheck`: `npm --prefix D:\medischedule\web run typecheck` → **0 lỗi** (exit code `0`).
- Backend `test-compile` (sau merge `main`): `.\mvnw.cmd test-compile` → **BUILD SUCCESS**.
- Backend unit test (`ReceptionDeskServiceTest`, `CheckoutBillingServiceTest`): **24/24 pass** trước khi merge `main`.
