-- Messages are kept in the notification tables already, so statistics read them there. Without their text.
CREATE VIEW activity.message AS
SELECT n.id AS message_id, s.subject_id, n.type, n.category, n.locale, d.channel, d.status, d.error_code,
       n.created_at, d.sent_at, d.delivered_at, d.opened_at, n.read_at
FROM notification n
JOIN notification_delivery d ON d.notification_id = n.id
LEFT JOIN activity.subject s ON s.user_id = n.user_id;
