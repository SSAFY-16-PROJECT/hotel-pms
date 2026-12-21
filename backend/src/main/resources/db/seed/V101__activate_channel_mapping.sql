UPDATE channel_mapping
SET status = 'ACTIVE',
    activated_at = now()
WHERE status = 'INACTIVE';
