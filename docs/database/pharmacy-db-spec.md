# DATABASE ARCHITECTURE CHANGES: Module Dược sĩ

## 1. Bảng hiện có được tái sử dụng

### `drug`

- Khóa chính `id`.
- `sale_price`, `min_stock`, `active` dùng cho danh mục, cảnh báo tồn, bán lẻ.

### `drug_batch`

- Khóa chính `id`.
- Unique `(drug_id, batch_no)`.
- `expiry_date`, `quantity` dùng FEFO và kiểm kê.

### `prescription`

- Đơn một lần cho mỗi lượt khám thông qua `UNIQUE(appointment_id)`.
- Status `DRAFT/SIGNED/DISPENSED`.
- `dispensed_by`, `dispensed_at` ghi dược sĩ và thời điểm cấp.

### `prescription_item`

- Thuốc gốc, số lượng, liều, số ngày.
- Thuốc thay thế và trạng thái thay thế `PENDING/APPROVED/REJECTED`.

### `invoice`, `invoice_item`

- Dùng cho bán lẻ: `invoice.appointment_id NULL`, `invoice.status UNPAID`.
- `invoice_item.drug_id` lưu thuốc và `invoice_item.service_id NULL`.

## 2. Bảng bổ sung đề xuất

### `drug_stock_adjustment`

- `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`
- `drug_id BIGINT NOT NULL REFERENCES drug(id)`
- `batch_id BIGINT REFERENCES drug_batch(id)`
- `quantity_before INTEGER NOT NULL`
- `quantity_after INTEGER NOT NULL`
- `change_quantity INTEGER NOT NULL`
- `reason VARCHAR(255) NOT NULL`
- `adjusted_by BIGINT NOT NULL REFERENCES users(id)`
- `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`
- `CHECK (quantity_after >= 0)`
- `CHECK (quantity_before + change_quantity = quantity_after)`

Index: `(drug_id, created_at DESC)`, `(batch_id, created_at DESC)`.

### `purchase_request`

- `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`
- `drug_id BIGINT NOT NULL REFERENCES drug(id)`
- `quantity INTEGER NOT NULL CHECK (quantity > 0)`
- `note VARCHAR(255)`
- `status VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED','ORDERED','CANCELLED'))`
- `requested_by BIGINT NOT NULL REFERENCES users(id)`
- `handled_by BIGINT REFERENCES users(id)`
- `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`
- `handled_at TIMESTAMPTZ`

Index: `(status, created_at DESC)`, `(drug_id, status)`.

## 3. Index hỗ trợ

- `prescription(status, signed_at DESC)` nếu có danh sách đơn chờ cấp.
- `prescription(dispensed_by, dispensed_at DESC)` cho lịch sử.
- `drug_batch(drug_id, expiry_date) WHERE quantity > 0` cho FEFO.
- `drug(active, name)` cho tìm danh mục.

## 4. Migration

- Không sửa V1–V22.
- Sau `git fetch origin main`, kiểm revision cao nhất và tạo một migration mới duy nhất theo quy ước `V<n>__pharmacy_ops.sql`.
- Migration làm bảng mới, index và CHECK constraint trong PostgreSQL 16.
- Không thêm dữ liệu demo vào migration; dữ liệu demo thuộc repeatable seed nếu cần.
