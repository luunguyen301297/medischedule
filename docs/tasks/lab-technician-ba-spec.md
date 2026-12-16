# BA SPEC: Phân hệ Nhân viên Xét nghiệm (`LAB_TECH`)

- **Trạng thái:** Đã phê duyệt (Status: Approved)
- **Độ phức tạp:** Trung bình
- **Domain:** Cận lâm sàng & Xét nghiệm (`LAB_TECH`, kết nối `D1`, `D5`)

## 1. Tổng quan & Mục tiêu

Khi bác sĩ chỉ định dịch vụ cận lâm sàng (`LabOrder`) loại `LAB` trong lúc khám bệnh (`D1`), phiếu chỉ định hiện chỉ có thể được chính bác sĩ hoặc `ADMIN` tự nhập kết quả ngay trên màn khám bệnh. Để đúng quy trình phòng khám thực tế, cần bổ sung vai trò **Nhân viên xét nghiệm (`LAB_TECH`)** với phân hệ làm việc riêng tại `/admin/lab`:

1. Nhận danh sách phiếu chỉ định từ bác sĩ (`ORDERED` / `IN_PROGRESS` / `DONE`), lọc theo ngày, trạng thái và từ khóa bệnh nhân/mã lịch.
2. Tiếp nhận mẫu / thực hiện xét nghiệm (`ORDERED` → `IN_PROGRESS`).
3. Nhập kết luận văn bản, bảng chỉ số xét nghiệm (mã, giá trị, đơn vị, ngưỡng tham chiếu) và đính kèm tệp ảnh/PDF kết quả → chuyển `DONE` để gửi trả về cho bác sĩ xem ngay ở màn Khám bệnh (`D1`) và Tra cứu EMR (`D5`).

## 2. Danh sách User Stories & Tiêu chí nghiệm thu (BDD)

- **US-01 (Vai trò & Điều hướng `LAB_TECH`):** Với vai trò là nhân viên xét nghiệm (`LAB_TECH`), tôi muốn được quản trị viên tạo tài khoản và khi đăng nhập được chuyển thẳng vào khu `/admin/lab` chỉ hiển thị mục Xét nghiệm, để thao tác tập trung và đúng phân quyền.
- **US-02 (Hàng chờ & Tiếp nhận xét nghiệm):** Với vai trò là `LAB_TECH` (hoặc `ADMIN`), tôi muốn xem danh sách phiếu chỉ định xét nghiệm theo ngày/trạng thái và bấm "Tiếp nhận" (`ORDERED` → `IN_PROGRESS`), để bác sĩ biết mẫu đang được xử lý.
- **US-03 (Trả kết quả xét nghiệm về cho Bác sĩ):** Với vai trò là `LAB_TECH` (hoặc `ADMIN`), tôi muốn nhập kết luận, chỉ số xét nghiệm và tải lên tệp ảnh/PDF kết quả để hoàn tất phiếu (`DONE`), để bác sĩ xem được ngay kết quả trong phiên khám (`D1`) và hồ sơ EMR (`D5`).
- **AC-01:** Tài khoản `LAB_TECH` đăng nhập chuyển thẳng `/admin/lab`; chỉ gọi được `/api/lab/**` (và bị từ chối `403` ở `/api/doctor/**`, `/api/admin/**`).
- **AC-02:** Phiếu `ORDERED` từ bác sĩ hiện ngay ở hàng chờ Xét nghiệm; bấm tiếp nhận chuyển sang `IN_PROGRESS` (ghi `receivedAt`, `performedBy`).
- **AC-03:** Nhập kết quả/chỉ số và upload file ảnh/PDF hợp lệ chuyển phiếu sang `DONE` (ghi `resultAt`, `performedBy`); `LabOrdersPanel` bên Bác sĩ tự động làm mới định kỳ để hiển thị ngay kết quả `DONE` mới về.
