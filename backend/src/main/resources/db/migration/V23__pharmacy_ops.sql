-- Kho Dược sĩ: kiểm kê, điều chỉnh tồn và đề nghị mua hàng.

CREATE TABLE drug_stock_adjustment (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    drug_id          BIGINT       NOT NULL REFERENCES drug (id),
    batch_id         BIGINT       REFERENCES drug_batch (id),
    quantity_before  INT          NOT NULL,
    quantity_after   INT          NOT NULL CHECK (quantity_after >= 0),
    change_quantity  INT          NOT NULL,
    reason           VARCHAR(255) NOT NULL,
    adjusted_by      BIGINT       NOT NULL REFERENCES users (id),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (quantity_before + change_quantity = quantity_after)
);

CREATE INDEX idx_drug_stock_adjustment_drug
    ON drug_stock_adjustment (drug_id, created_at DESC);
CREATE INDEX idx_drug_stock_adjustment_batch
    ON drug_stock_adjustment (batch_id, created_at DESC);

CREATE TABLE purchase_request (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    drug_id      BIGINT       NOT NULL REFERENCES drug (id),
    quantity     INT          NOT NULL CHECK (quantity > 0),
    note         VARCHAR(255),
    status       VARCHAR(12)  NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'ORDERED', 'CANCELLED')),
    requested_by BIGINT       NOT NULL REFERENCES users (id),
    handled_by   BIGINT       REFERENCES users (id),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    handled_at   TIMESTAMPTZ
);

CREATE INDEX idx_purchase_request_status
    ON purchase_request (status, created_at DESC);
CREATE INDEX idx_purchase_request_drug
    ON purchase_request (drug_id, status);

CREATE INDEX idx_prescription_status_signed
    ON prescription (status, signed_at DESC);
CREATE INDEX idx_prescription_dispensed
    ON prescription (dispensed_by, dispensed_at DESC);
CREATE INDEX idx_drug_batch_fefo_available
    ON drug_batch (drug_id, expiry_date) WHERE quantity > 0;
CREATE INDEX idx_drug_active_name
    ON drug (active, name);
