# API SPECIFICATION: Module Dược sĩ

## 1. Quy tắc chung

- Prefix: `/api/pharmacy/**`
- Phân quyền mặc định: `@PreAuthorize("hasAnyRole('ADMIN','PHARMACIST')")`
- Không thu tiền trong module Dược sĩ; bán lẻ tạo hóa đơn `UNPAID`.
- Lỗi dùng schema `{code, message, fields}` hiện có.

## 2. Danh mục thuốc

### GET /api/pharmacy/drugs

- **Mô tả:** Tìm danh mục thuốc và lọc theo trạng thái.
- **Query:** `q` chuỗi tùy chọn, `active` boolean tùy chọn, `page` mặc định 0, `size` mặc định 20.
- **Response 200:** `{ content: DrugSummary[], page, size, totalElements, totalPages }`
- **DrugSummary:** `id`, `name`, `activeIngredient`, `unit`, `salePrice`, `minStock`, `active`, `availableQuantity`, `lowStock`.

### GET /api/pharmacy/drugs/{drugId}

- **Mô tả:** Chi tiết thuốc và các lô.
- **Response 200:** `DrugDetail`.
- **Error:** 404 `DRUG_NOT_FOUND`.

### GET /api/pharmacy/drugs/{drugId}/batches

- **Response 200:** danh sách `DrugBatchRow[]`: `id`, `batchNo`, `expiryDate`, `quantity`, `importPrice`, `supplier`, `receivedAt`, `expired`.

### POST /api/pharmacy/drugs/{drugId}/batches

- **Request:** `batchNo` bắt buộc, `expiryDate` bắt buộc, `quantity` >= 0, `importPrice` >= 0, `supplier` tùy chọn.
- **Response 201:** `DrugBatchRow`.
- **Error:** 400 `INVALID_BATCH`, 409 `BATCH_EXISTS`, 404 `DRUG_NOT_FOUND`.

## 3. Tồn kho

### GET /api/pharmacy/stock/alerts

- **Mô tả:** Tồn thấp và lô sắp hết hạn đã hết hạn.
- **Response 200:** `{ lowStock: LowStockRow[], expiringSoon: ExpiringBatchRow[], expired: ExpiringBatchRow[] }`

### POST /api/pharmacy/stock-adjustments

- **Request:** `drugId`, `batchId` bắt buộc, `changeQuantity` nguyên âm/dương, `reason` 1–255 ký tự.
- **Response 200:** `StockAdjustmentRow`.
- **Error:** 400 `INVALID_ADJUSTMENT`, 409 `STOCK_WENT_NEGATIVE`, 404 `DRUG_NOT_FOUND`/`BATCH_NOT_FOUND`.

### POST /api/pharmacy/purchase-requests

- **Request:** `drugId`, `quantity` > 0, `note` tối đa 255 tùy chọn.
- **Response 201:** `PurchaseRequestRow`.
- **Error:** 404 `DRUG_NOT_FOUND`, 400 `INVALID_PURCHASE_REQUEST`.

### GET /api/pharmacy/purchase-requests

- **Query:** `status` tùy chọn, `page`, `size`.
- **Response 200:** trang `PurchaseRequestRow`.

## 4. Đơn thuốc

### GET /api/pharmacy/prescriptions

- **Query:** `q` mã đơn/tên bệnh nhân, `status` `SIGNED` hoặc `DISPENSED`, `page`, `size`.
- **Response 200:** trang `PrescriptionRow`.

### GET /api/pharmacy/prescriptions/{prescriptionId}

- **Response 200:** `PrescriptionDetail`: thông tin đơn, bệnh nhân, lượt khám, danh sách dòng và tồn khả dụng.
- **Error:** 404 `PRESCRIPTION_NOT_FOUND`.

### POST /api/pharmacy/prescriptions/{prescriptionId}/dispense

- **Mô tả:** Cấp toàn bộ đơn trong một transaction theo FEFO.
- **Response 200:** `PrescriptionDetail` ở trạng thái `DISPENSED`.
- **Error:** 409 `PRESCRIPTION_ALREADY_DISPENSED`, `PRESCRIPTION_NOT_SIGNED`, `INSUFFICIENT_STOCK`, 404 `PRESCRIPTION_NOT_FOUND`.

### POST /api/pharmacy/prescriptions/{prescriptionId}/items/{itemId}/substitutions

- **Phân quyền:** `PHARMACIST`/`ADMIN` tạo đề xuất.
- **Request:** `substituteDrugId` bắt buộc, `reason` tùy chọn 1–255.
- **Response 200:** `PrescriptionItemRow` với `substituteStatus=PENDING`.
- **Error:** 409 `SUBSTITUTE_NOT_ALLOWED`, 404 `PRESCRIPTION_ITEM_NOT_FOUND`/`DRUG_NOT_FOUND`.

## 5. Bán thuốc không kê đơn

### POST /api/pharmacy/over-the-counter/sales

- **Request:** `patientId` tùy chọn, `items[]` bắt buộc: `drugId`, `quantity` > 0.
- **Luồng:** kiểm tồn FEFO → tạo hóa đơn `UNPAID` → tạo `invoice_item` → trừ kho trong cùng transaction.
- **Response 201:** `OverTheCounterSaleResponse` gồm `invoiceId`, `invoiceNo`, `total`, `status`, `items`.
- **Error:** 400 `EMPTY_SALE_ITEMS`, `INVALID_QUANTITY`, 409 `INSUFFICIENT_STOCK`, 404 `DRUG_NOT_FOUND`/`PATIENT_NOT_FOUND`.

## 6. Lịch sử

### GET /api/pharmacy/dispensing-history

- **Query:** `from`, `to`, `q`, `page`, `size`.
- **Response 200:** trang đơn đã `DISPENSED` gồm mã đơn, tên bệnh nhân, dược sĩ, thời điểm cấp.
