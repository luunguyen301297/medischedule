-- Đánh giá lượt khám (task visit-review): dùng lại bảng feedback (V6, module aftercare).
-- Một điểm dịch vụ chung + điểm bác sĩ (score_doctor có sẵn); các cột chi tiết cũ và nps để NULL.
ALTER TABLE feedback ALTER COLUMN nps DROP NOT NULL;
ALTER TABLE feedback ADD COLUMN score_service SMALLINT CHECK (score_service BETWEEN 1 AND 5);
-- Ghi tại thời điểm gửi để thống kê theo bác sĩ / bệnh nhân không phải join qua appointment.
ALTER TABLE feedback ADD COLUMN patient_id BIGINT REFERENCES patient (id);
ALTER TABLE feedback ADD COLUMN doctor_id  BIGINT REFERENCES staff (id);
ALTER TABLE feedback ADD CONSTRAINT chk_feedback_comment_len CHECK (comment IS NULL OR char_length(comment) <= 1000);
CREATE INDEX idx_feedback_patient ON feedback (patient_id);
CREATE INDEX idx_feedback_doctor  ON feedback (doctor_id, created_at DESC);
