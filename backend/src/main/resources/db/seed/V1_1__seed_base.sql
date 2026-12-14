INSERT INTO hotel_setting (id, hotel_code, name, current_business_date, check_in_time, check_out_time, night_audit_time)
VALUES (1, 'HSD', '호텔 싸피', CURRENT_DATE, '15:00', '11:00', '02:00');

INSERT INTO app_user (login_id, password_hash, name, role, active) VALUES
    ('admin1', '$2a$10$fIJDXkuxzSgEXrWalY3Rbuo9j9jUtbmv8LATFFGkpNcnjxGw2VhXy', '김지훈', 'ADMIN', true),
    ('admin2', '$2a$10$fIJDXkuxzSgEXrWalY3Rbuo9j9jUtbmv8LATFFGkpNcnjxGw2VhXy', '이서연', 'ADMIN', true),
    ('hk1', '$2a$10$fIJDXkuxzSgEXrWalY3Rbuo9j9jUtbmv8LATFFGkpNcnjxGw2VhXy', '박민수', 'HOUSEKEEPING', true),
    ('hk2', '$2a$10$fIJDXkuxzSgEXrWalY3Rbuo9j9jUtbmv8LATFFGkpNcnjxGw2VhXy', '최유진', 'HOUSEKEEPING', true),
    ('hk3', '$2a$10$fIJDXkuxzSgEXrWalY3Rbuo9j9jUtbmv8LATFFGkpNcnjxGw2VhXy', '정다은', 'HOUSEKEEPING', true),
    ('hk4', '$2a$10$fIJDXkuxzSgEXrWalY3Rbuo9j9jUtbmv8LATFFGkpNcnjxGw2VhXy', '강현우', 'HOUSEKEEPING', true),
    ('hk5', '$2a$10$fIJDXkuxzSgEXrWalY3Rbuo9j9jUtbmv8LATFFGkpNcnjxGw2VhXy', '윤하늘', 'HOUSEKEEPING', true),
    ('system', NULL, '시스템', 'SYSTEM', true);

INSERT INTO room_type (code, rank, name_ko, name_en, base_occupancy, max_occupancy, description, overbook_rate, on_sale) VALUES
    ('STD', 1, '스탠다드', 'Standard', 2, 3, '더블 또는 트윈 침대, 1~5층', 0.050, true),
    ('SUP', 2, '슈페리어', 'Superior', 2, 3, '넓은 객실, 6~8층', 0.050, true),
    ('DLX', 3, '디럭스', 'Deluxe', 2, 4, '욕조가 있는 고층 객실, 9~10층', 0.050, true),
    ('STE', 4, '스위트', 'Suite', 2, 4, '거실이 따로 있는 10층 객실', 0.000, true);

INSERT INTO rate_plan (code, name_ko, name_en, cancel_policy, free_cancel_days, on_sale) VALUES
    ('FLEX', '무료 취소', 'Free cancellation', 'FREE_CANCEL', 3, true),
    ('NR', '환불 불가', 'Non-refundable', 'NON_REFUNDABLE', NULL, true);

INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
SELECT (r.floor * 100 + r.pos)::text,
       r.floor,
       (SELECT id FROM room_type WHERE code = r.type_code),
       'INSPECTED',
       array_remove(ARRAY[
           CASE WHEN r.floor >= 8 THEN 'HIGH_FLOOR' WHEN r.floor <= 3 THEN 'LOW_FLOOR' END,
           CASE WHEN r.pos <= 2 THEN 'NEAR_ELEVATOR' WHEN r.pos >= 7 THEN 'FAR_ELEVATOR' END,
           CASE WHEN r.pos IN (1, 8) THEN 'CORNER' END,
           CASE WHEN r.pos % 2 = 0 THEN 'AWAY_FROM_ROAD' END,
           CASE WHEN r.pos % 2 = 1 AND r.floor >= 6 THEN 'CITY_VIEW' END,
           CASE WHEN r.type_code IN ('DLX', 'STE') OR (r.type_code = 'SUP' AND r.pos IN (4, 5)) THEN 'BATHTUB' END
       ], NULL)::text[],
       true
FROM (
    SELECT f AS floor,
           p AS pos,
           CASE
               WHEN f <= 5 THEN 'STD'
               WHEN f <= 8 THEN 'SUP'
               WHEN f = 9 OR p <= 4 THEN 'DLX'
               ELSE 'STE'
           END AS type_code
    FROM generate_series(1, 10) AS f, generate_series(1, 8) AS p
) AS r
ORDER BY r.floor, r.pos;

INSERT INTO channel_mapping (ota_product_code, room_type_id, rate_plan_id, status)
SELECT 'HSD-' || t.code || '-' || p.code, t.id, p.id, 'INACTIVE'
FROM room_type t CROSS JOIN rate_plan p
WHERE NOT (t.code = 'STE' AND p.code = 'NR')
ORDER BY t.rank, p.code;

INSERT INTO channel_mapping (ota_product_code, status) VALUES ('HSD-STE-NR', 'UNMAPPED');
