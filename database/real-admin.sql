-- Suggested starter administrator for the local real-data database.
-- Apply after application.sql and data.sql. A collision leaves the existing account intact.
BEGIN;

WITH staff AS (
    INSERT INTO app_user (user_id, username, email, password_hash)
    VALUES (-100, 'real-admin', 'real-admin@example.test',
        'pbkdf2-sha256$600000$lxFsUQgOeU2bsoCw5WFwxw==$KJZPqjH2IeuU5rlm5Q78L33VD0yulPhNbmD5F8i/9Mo=')
    ON CONFLICT DO NOTHING
    RETURNING user_id
), membership AS (
    INSERT INTO member (user_id, plan_id)
    SELECT user_id, (
        SELECT plan_id FROM membership_plan WHERE monthly_price=0 ORDER BY (name='Free') DESC, plan_id LIMIT 1
    ) FROM staff
)
INSERT INTO administrator (user_id, admin_level, department)
SELECT user_id, 1, 'Catalog' FROM staff;

COMMIT;
