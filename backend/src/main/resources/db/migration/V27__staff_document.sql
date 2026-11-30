-- Giấy tờ chuyên môn (chứng chỉ hành nghề, bằng cấp...) của nhân viên. File nằm trên MinIO dưới private/, chỉ admin đọc.
CREATE TABLE staff_document (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    staff_id      BIGINT       NOT NULL REFERENCES staff (id) ON DELETE CASCADE,
    type          VARCHAR(20)  NOT NULL CHECK (type IN ('LICENSE', 'DEGREE', 'OTHER')),
    name          VARCHAR(150) NOT NULL,
    object_key    VARCHAR(255) NOT NULL UNIQUE,   -- khoá MinIO, không trả ra client
    content_type  VARCHAR(100) NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    uploaded_by   BIGINT       REFERENCES users (id),
    uploaded_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX ix_staff_document_staff ON staff_document (staff_id, uploaded_at);
