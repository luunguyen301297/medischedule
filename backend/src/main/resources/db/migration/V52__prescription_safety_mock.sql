-- Dữ liệu mẫu để thử rà soát đơn và nhắc thuốc theo bữa ăn. Chạy lại không tạo trùng.

INSERT INTO drug (name, active_ingredient, unit, sale_price, min_stock)
SELECT v.name, v.ingredient, v.unit, v.price, 20
FROM (VALUES ('Ibuprofen 400mg', 'Ibuprofen', 'Viên nén', 1800),
             ('Warfarin 5mg', 'Warfarin', 'Viên nén', 2500),
             ('Clarithromycin 500mg', 'Clarithromycin', 'Viên nén', 7500),
             ('Simvastatin 20mg', 'Simvastatin', 'Viên nén', 2200),
             ('Cefuroxim 500mg', 'Cefuroxim', 'Viên nén', 8500)) AS v(name, ingredient, unit, price)
WHERE NOT EXISTS (SELECT 1 FROM drug d WHERE d.name = v.name);

INSERT INTO drug_batch (drug_id, batch_no, expiry_date, quantity, import_price, supplier)
SELECT d.id, 'MOCK-V52', CURRENT_DATE + 540, 500, round(d.sale_price * 0.7), 'Dược mẫu'
FROM drug d
WHERE d.name IN ('Ibuprofen 400mg', 'Warfarin 5mg', 'Clarithromycin 500mg', 'Simvastatin 20mg', 'Cefuroxim 500mg',
                 'Omeprazol 20mg', 'Metformin 500mg')
ON CONFLICT (drug_id, batch_no) DO NOTHING;

-- Đơn đã phát hôm nay cho tài khoản bệnh nhân mẫu 0396777333 (V32), gắn vào lượt khám mẫu đã xong mà chưa có đơn
DO
$$
DECLARE
    v_user BIGINT;
    v_a    BIGINT;
    v_rx   BIGINT;
BEGIN
    FOR v_user IN SELECT id FROM users WHERE phone = '0396777333' LOOP
        SELECT a.id INTO v_a
        FROM appointment a JOIN patient p ON p.id = a.patient_id
        WHERE p.owner_user_id = v_user AND p.merged_into_id IS NULL AND a.status = 'DONE'
          AND a.booking_code LIKE 'MOCK%'
          AND NOT EXISTS (SELECT 1 FROM prescription x WHERE x.appointment_id = a.id)
        ORDER BY a.visit_date DESC, a.id DESC LIMIT 1;
        CONTINUE WHEN v_a IS NULL;

        INSERT INTO prescription (appointment_id, national_rx_code, status, signed_at, dispensed_at)
        VALUES (v_a, 'MOCKV52-' || v_user, 'DISPENSED', now(), now())
        ON CONFLICT DO NOTHING RETURNING id INTO v_rx;
        CONTINUE WHEN v_rx IS NULL;

        INSERT INTO prescription_item (prescription_id, drug_id, quantity, dosage, days,
                                       intake_slots, meal_relation, meal_offset_minutes)
        VALUES (v_rx, (SELECT id FROM drug WHERE name = 'Omeprazol 20mg' ORDER BY id LIMIT 1), 60,
                'Mỗi lần 1 viên', 30, 'MORNING,EVENING', 'BEFORE_MEAL', 30),
               (v_rx, (SELECT id FROM drug WHERE name = 'Metformin 500mg' ORDER BY id LIMIT 1), 60,
                'Mỗi lần 1 viên', 30, 'MORNING,EVENING', 'WITH_MEAL', 0),
               (v_rx, (SELECT id FROM drug WHERE name = 'Atorvastatin 20mg' ORDER BY id LIMIT 1), 30,
                'Mỗi lần 1 viên', 30, 'BEDTIME', 'ANY', 0);
        v_rx := NULL;
    END LOOP;
END
$$;
