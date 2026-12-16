-- Chỉnh thời lượng khám mặc định sang 10 phút/lượt cho chuyên khoa và các ca khám từ hôm nay
ALTER TABLE specialty ALTER COLUMN slot_minutes SET DEFAULT 10;

UPDATE specialty
SET slot_minutes = 10
WHERE slot_minutes = 15;

UPDATE shift
SET slot_minutes = 10,
    max_patients = GREATEST(1, FLOOR(EXTRACT(EPOCH FROM (end_time - start_time)) / 60 / 10))::SMALLINT
WHERE work_date >= CURRENT_DATE
  AND slot_minutes = 15;

