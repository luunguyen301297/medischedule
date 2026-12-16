-- Hỗ trợ check-out thanh toán & xuất hóa đơn tại quầy lễ tân (ghi chú, lý do hoàn tiền, thời điểm tạo).

ALTER TABLE invoice ADD COLUMN IF NOT EXISTS note TEXT;
ALTER TABLE invoice ADD COLUMN IF NOT EXISTS refund_reason VARCHAR(255);
ALTER TABLE invoice ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT now();

CREATE INDEX IF NOT EXISTS idx_invoice_status_paid_at ON invoice (status, paid_at DESC);
