-- Chat CSKH (task support-chat): vai trò SUPPORT, hội thoại và tin nhắn giữa khách và đội CSKH.
-- Mỗi khách (một tài khoản bệnh nhân hoặc một mã trình duyệt vãng lai) chỉ có một hội thoại liên tục (GĐ-06).

INSERT INTO roles (id, code, name) VALUES (6, 'SUPPORT', 'CSKH') ON CONFLICT DO NOTHING;

CREATE TABLE support_conversations (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    patient_user_id      BIGINT       REFERENCES users (id),          -- bệnh nhân đã đăng nhập
    visitor_token_hash   VARCHAR(64),                                 -- sha256 hex của X-Visitor-Token
    status               VARCHAR(16)  NOT NULL DEFAULT 'NEW'
                         CHECK (status IN ('NEW', 'OPEN', 'CLOSED')),
    assignee_id          BIGINT       REFERENCES users (id),          -- người trả lời đầu tiên
    staff_unread         INT          NOT NULL DEFAULT 0,             -- tin khách đội CSKH chưa đọc
    customer_unread      INT          NOT NULL DEFAULT 0,             -- tin nhân viên khách chưa đọc
    last_message_at      TIMESTAMPTZ,
    last_message_preview VARCHAR(200),
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_support_conv_owner CHECK ((patient_user_id IS NULL) <> (visitor_token_hash IS NULL))
);

CREATE UNIQUE INDEX uq_support_conv_patient ON support_conversations (patient_user_id) WHERE patient_user_id IS NOT NULL;
CREATE UNIQUE INDEX uq_support_conv_visitor ON support_conversations (visitor_token_hash) WHERE visitor_token_hash IS NOT NULL;
CREATE INDEX idx_support_conv_last ON support_conversations (last_message_at DESC);
CREATE INDEX idx_support_conv_status_last ON support_conversations (status, last_message_at DESC);

CREATE TABLE support_messages (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,   -- thứ tự hiển thị theo id
    conversation_id BIGINT        NOT NULL REFERENCES support_conversations (id),
    sender_type     VARCHAR(10)   NOT NULL CHECK (sender_type IN ('CUSTOMER', 'STAFF')),
    staff_user_id   BIGINT        REFERENCES users (id),
    body            VARCHAR(2000) NOT NULL CHECK (length(btrim(body)) > 0),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_support_msg_staff CHECK ((sender_type = 'STAFF') = (staff_user_id IS NOT NULL))
);

CREATE INDEX idx_support_msg_conv ON support_messages (conversation_id, id DESC);
