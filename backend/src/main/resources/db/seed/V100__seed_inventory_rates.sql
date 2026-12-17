INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count, stop_sell, min_stay)
SELECT t.id,
       d::date,
       (SELECT count(*) FROM room r WHERE r.room_type_id = t.id AND r.active),
       0,
       0,
       false,
       1
FROM room_type t
CROSS JOIN hotel_setting h
CROSS JOIN generate_series(h.current_business_date, h.current_business_date + 364, interval '1 day') AS d
ORDER BY t.rank, d;

INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)
SELECT i.room_type_id,
       p.id,
       i.stay_date,
       CASE p.code WHEN 'NR' THEN round(b.amount * 0.9, -3) ELSE b.amount END
FROM inventory i
JOIN room_type t ON t.id = i.room_type_id
JOIN (VALUES ('STD', 120000), ('SUP', 150000), ('DLX', 200000), ('STE', 350000)) AS b (code, amount)
    ON b.code = t.code
CROSS JOIN rate_plan p
ORDER BY t.rank, p.id, i.stay_date;
