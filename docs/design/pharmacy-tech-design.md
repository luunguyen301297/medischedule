# TECHNICAL DESIGN: Module Dược sĩ — DS0–DS3

- **Target Component/Layer:** Fullstack backend + web
- **Database Schema Changes:** Tận dụng entity `drug`, `drug_batch`, `prescription`, `prescription_item`, `invoice`, `invoice_item`; bổ sung bảng/bản ghi nếu cần cho kiểm kê và đề nghị mua hàng theo migration tiếp theo.
- **Processing Flow / Sequence:** PHARMACIST → `/admin/pharmacy` → `/api/pharmacy/**` → PharmacyService → repository thuộc pharmacy/billing → PostgreSQL; thao tác cấp phát FEFO chạy trong transaction.
- **API Contract Overview:** CRUD danh mục/lô, tìm/lấy đơn, cấp phát, đề xuất thay thế, kiểm kê, cảnh báo kho, bán thuốc không kê đơn, lịch sử cấp phát.
- **Permission Model:** `PHARMACIST` và `ADMIN` truy cập khu Dược sĩ; thao tác cấp phát/kiểm kê/bán lẻ cần `PHARMACIST` hoặc `ADMIN`; bác sĩ duyệt thay thế; các vai trò khác bị 403.

## 1. Quyết định kiến trúc

### Tái sử dụng entity hiện có

Schema V6 đã có đủ dữ liệu cốt lõi:

- `drug`: danh mục và ngưỡng tồn tối thiểu.
- `drug_batch`: lô, hạn dùng, số lượng, giá nhập.
- `prescription`: đơn thuốc, trạng thái, dược sĩ cấp, thời điểm cấp.
- `prescription_item`: dòng đơn, thuốc thay thế, trạng thái thay thế.
- `invoice`, `invoice_item`: hóa đơn đơn thuốc/bán lẻ.

Backend sẽ bổ sung cấu trúc service/repository/controller/dto theo pattern module hiện có. Không gọi repository module khác từ pharmacy; hóa đơn được thao tác qua billing service nếu cần, đơn thuốc được truy cập qua pharmacy repository/service.

### Hạ tầng migration

Revision kế tiếp trên `origin/main` phải được xác nhận lại trước commit. Theo migration hiện tại cao nhất là V22, migration phần Dược sĩ dự kiến là `V23__pharmacy_ops.sql`, nhưng branch có thể được người khác push thêm migration trước khi merge nên bắt buộc chạy `git fetch origin main` ngay trước tạo file.

MVP thiết kế nên không sửa cột entity đã có nếu chưa cần. Migration có thể thêm:

- `drug_stock_adjustment`: ghi kiểm kê/chênh lệch tồn kho.
- `purchase_request`: đề nghị mua hàng.
- Index phục vụ tìm đơn, lịch cấp phát, cảnh báo tồn/lô.
- Đảm bảo tồn kho FEFO không âm bằng transaction và khóa lô.

Các tên/bản ghi cụ thể phải được Tech Lead xác nhận trước khi thay đổi schema.

## 2. Quy tắc nghiệp vụ

### Cấp phát đơn

Chỉ cho phép cấp đơn ở trạng thái `SIGNED`.

Luồng:

1. Tìm đơn theo mã liên thông hoặc id; tải danh sách dòng đơn.
2. Với từng dòng, xác định thuốc cấp thực tế:
   - dùng `drug` gốc nếu không có thay thế;
   - dùng `substituteDrug` chỉ khi `substituteStatus = APPROVED`.
3. Tính tổng tồn khả dụng của các lô còn hạn và còn quantity > 0.
4. Khóa/đọc các lô theo thứ tự `expiry_date ASC, id ASC` trong transaction.
5. Nếu thiếu bất kỳ thuốc nào, không trừ lô và không đổi trạng thái đơn.
6. Trừ lô đủ số lượng, lưu `dispensedBy` và `dispensedAt`, đổi đơn sang `DISPENSED`.

Hai dược sĩ cấp cùng đơn phải không tạo trùng: kiểm tra và cập nhật trạng thái trong cùng transaction, dùng lock đơn hoặc cập nhật điều kiện trạng thái trong repository.

### FEFO

Bộ cấp phát bỏ qua lô hết hạn. Dữ liệu có thể gồm lô đã hết hạn nhưng `quantity` vẫn lớn; lô này không tính khả dụng và không được trừ.

### Thay thế thuốc

Dược sĩ tạo đề xuất bằng `substituteDrug + PENDING`; không sửa trực tiếp thuốc gốc. Bác sĩ duyệt qua luồng riêng bên ngoài phạm vi frontend Dược sĩ:

- `APPROVED`: cho phép cấp thuốc thay thế.
- `REJECTED`: không cấp thuốc thay thế.
- `PENDING`: không cấp dòng thay bằng thay thế.

Bác sĩ và dược sĩ không được tự đẩy đề xuất sang trạng thái không thuộc vai trò mình.

### Nhập kho và kiểm kê

- Nhập kho: tạo/cộng lô theo `drug_id + batch_no` theo unique hiện có.
- Kiểm kê: ghi số thực tế, chênh lệch và người thực hiện; cập nhật quantity lô sau khi đã validate.
- Điều chỉnh không được làm quantity âm.
- Hết hạn: không cho nhập lô đã hết hạn cho mục đích bán/cấp phát.
- Cảnh báo tồn: tổng quantity các lô khả dụng theo thuốc < `minStock`.

### Bán thuốc không kê đơn

Khi phòng khám cho phép bán lẻ:

1. Nhập danh mục thuốc và số lượng.
2. Kiểm tồn đủ theo FEFO.
3. Tạo `invoice` với `appointmentId = NULL`, `status = UNPAID`, `patientId` nếu có hồ sơ; không thu tiền trong module Dược sĩ.
4. Tạo `invoice_item` cho từng dòng thuốc với giá chốt theo `drug.salePrice`.
5. Trừ kho theo FEFO trong cùng transaction.

Nếu sinh hóa đơn fail sau trừ kho hoặc trừ kho fail sau tạo hóa đơn, toàn bộ transaction phải rollback.

## 3. API contract

Prefix đề xuất: `/api/pharmacy/**`.

Controller cấp quyền:

- `@PreAuthorize("hasAnyRole('ADMIN','PHARMACIST')")` cho danh mục, lô, kiểm kê, cấp phát, lịch sử.
- Tác vụ bác sĩ duyệt thay thế thuộc module emr/doctor và dùng role `DOCTOR`.

Endpoints sơ bộ:

- `GET /api/pharmacy/drugs?q=&active=`
- `GET /api/pharmacy/drugs/{drugId}`
- `GET /api/pharmacy/drugs/{drugId}/batches`
- `POST /api/pharmacy/drugs/{drugId}/batches`
- `GET /api/pharmacy/stock/alerts`
- `POST /api/pharmacy/stock-adjustments`
- `GET /api/pharmacy/prescriptions?q=&status=&page=&size=`
- `GET /api/pharmacy/prescriptions/{id}`
- `POST /api/pharmacy/prescriptions/{id}/dispense`
- `POST /api/pharmacy/prescriptions/{id}/items/{itemId}/substitutions`
- `POST /api/pharmacy/over-the-counter/sales`
- `GET /api/pharmacy/dispensing-history?from=&to=&q=&page=&size=`
- `POST /api/pharmacy/purchase-requests`

Response dùng record DTO; không trả entity JPA. Lỗi nghiệp vụ ném `ApiException` như codebase hiện có: không đủ tồn, đơn đã cấp, đơn không hợp lệ, lô không tồn tại, điều chỉnh làm tồn âm.

## 4. Frontend

Tạo khu `web/src/features/admin/pharmacy/` với:

- `api.ts`: tất cả gọi API qua Axios shared.
- `PharmacyPage.tsx`: tab hoặc phân trang chức năng.
- `pharmacy.css`: dùng CSS variables, đúng convention.
- `index.ts`: export page nếu cần.

Gắn route `/admin/pharmacy` thay `ComingSoonPage`.

Route guard:

- `ADMIN` và `PHARMACIST` được truy cập `/admin/pharmacy`.
- `RECEPTIONIST`, `DOCTOR`, `PATIENT` không được truy cập.
- Sau đăng nhập, `PHARMACIST` chuyển thẳng `/admin/pharmacy`; `RECEPTIONIST` vẫn giữ luồng hiện tại.
- `AdminLayout` cần tách menu role: tránh RECEPTIONIST thấy menu Dược sĩ.

Giao diện gồm:

- Tab Đơn thuốc: tìm và cấp phát.
- Tab Tồn kho: danh mục, nhập lô, kiểm kê, cảnh báo.
- Tab Bán lẻ: chọn thuốc/số lượng/xác nhận tạo hóa đơn.
- Tab Lịch sử: đơn đã cấp phát.
- Tab Đề nghị mua hàng nếu schema và scope được TL duyệt.

Không sửa `ComingSoonPage` của H trừ việc thay route Dược sĩ tại `AdminRoutes.tsx`.

## 5. Rủi ro và edge cases

- Hai dược sĩ cấp cùng một đơn: lock đơn và trừ tồn trong một transaction.
- Hai dược sĩ xuất cùng lô: khóa lô hoặc dùng update quantity có điều kiện quantity đủ.
- Dữ liệu không nhất quán: rollback toàn bộ transaction cấp phát/bán lẻ.
- Thay thế chưa duyệt: không trừ thuốc thay thế.
- Lô hết hạn: không tính FEFO khả dụng.
- Phân quyền: controller và route frontend đều kiểm role.
- Lịch sử cấp phát: không cho sửa sau `DISPENSED`.
- Thanh toán: module Dược sĩ tạo hóa đơn `UNPAID`; không thu tiền hoặc set `PAID`.
- Migration: không sửa V1–V22 đã chạy; tạo V23 nếu thực sự là migration tiếp theo.
- Xung đột nhánh: tránh sửa module lễ tân; nếu sửa AdminLayout/AdminRoutes/HomePage thì tách nhỏ và review cùng H.

## 6. Phạm vi implementation

Cần code mới:

- DTO, repository, service, controller trong `pharmacy`.
- DTO/record cần thêm cho kiểm kê và bán lẻ.
- Migration PostgreSQL cho bảng điều chỉnh/đề nghị nếu được TL duyệt.
- Frontend pharmacy feature và route/guard liên quan.
- Test unit/service/integration và test phân quyền.

Không triển khai trong MVP kỹ thuật:

- Gọi hệ thống đơn thuốc quốc gia thật.
- Thanh toán QR/thẻ trong khu Dược sĩ.
- Tự cấp phát thay thuốc chưa được bác sĩ duyệt.
