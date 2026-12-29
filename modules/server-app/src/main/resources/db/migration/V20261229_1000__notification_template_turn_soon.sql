-- Without it, the message about the wait says "Estimated wait: 0 min." to the first person in the line.
INSERT INTO notification_template (id, template_key, channel, locale, version, subject, body, variables, active, created_at) VALUES
    (gen_random_uuid(), 'queue.turn_soon', 'ANY', 'en', 1,
     'Queue update',
     'It''s almost your turn.',
     '[]', TRUE, now()),
    (gen_random_uuid(), 'queue.turn_soon', 'ANY', 'fr', 1,
     'File d''attente',
     'C''est bientôt votre tour.',
     '[]', TRUE, now());
