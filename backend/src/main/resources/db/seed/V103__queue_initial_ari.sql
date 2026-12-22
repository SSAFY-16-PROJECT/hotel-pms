INSERT INTO outbox_message (message_type, merge_key, status, attempts, created_at)
SELECT 'ARI_UPDATE',
       'ARI:' || i.room_type_id || ':' || to_char(i.stay_date, 'YYYY-MM-DD'),
       'PENDING',
       0,
       now()
FROM inventory i
CROSS JOIN hotel_setting h
WHERE i.stay_date >= h.current_business_date
  AND EXISTS (SELECT 1 FROM channel_mapping m
              WHERE m.room_type_id = i.room_type_id AND m.status IN ('ACTIVE', 'CLOSED'))
ORDER BY i.stay_date, i.room_type_id
ON CONFLICT (merge_key) WHERE status = 'PENDING' DO NOTHING;
