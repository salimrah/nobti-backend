-- When the client was reminded; empty means not yet.
ALTER TABLE appointment ADD COLUMN day_reminder_at TIMESTAMP;
ALTER TABLE appointment ADD COLUMN soon_reminder_at TIMESTAMP;

INSERT INTO notification_template (id, template_key, channel, locale, version, subject, body, variables, active, created_at) VALUES
    (gen_random_uuid(), 'appointment.booked', 'ANY', 'en', 1, 'New appointment', '{{date}}, {{time}}{{who}}', '["date","time","who"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.booked', 'ANY', 'fr', 1, 'Nouveau rendez-vous', '{{date}}, {{time}}{{who}}', '["date","time","who"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.booked', 'ANY', 'es', 1, 'Nueva cita', '{{date}}, {{time}}{{who}}', '["date","time","who"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.booked', 'ANY', 'ar', 1, 'موعد جديد', '{{date}}، {{time}}{{who}}', '["date","time","who"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.cancelled_by_client', 'ANY', 'en', 1, 'Cancelled by the client', '{{date}}, {{time}}{{who}}', '["date","time","who"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.cancelled_by_client', 'ANY', 'fr', 1, 'Annulé par le client', '{{date}}, {{time}}{{who}}', '["date","time","who"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.cancelled_by_client', 'ANY', 'es', 1, 'Cancelada por el cliente', '{{date}}, {{time}}{{who}}', '["date","time","who"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.cancelled_by_client', 'ANY', 'ar', 1, 'ألغى الزبون الموعد', '{{date}}، {{time}}{{who}}', '["date","time","who"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.reminder', 'ANY', 'en', 1, 'Your appointment', '{{providerName}}: {{date}}, {{time}}.', '["providerName","date","time"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.reminder', 'ANY', 'fr', 1, 'Votre rendez-vous', '{{providerName}} : {{date}}, {{time}}.', '["providerName","date","time"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.reminder', 'ANY', 'es', 1, 'Tu cita', '{{providerName}}: {{date}}, {{time}}.', '["providerName","date","time"]', TRUE, now()),
    (gen_random_uuid(), 'appointment.reminder', 'ANY', 'ar', 1, 'موعدك', '{{providerName}}: {{date}}، {{time}}.', '["providerName","date","time"]', TRUE, now());
