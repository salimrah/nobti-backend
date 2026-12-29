-- Why Nobti did not approve the business, in the words of the reviewer. Empty once the owner applies again.
ALTER TABLE provider ADD COLUMN rejection_reason VARCHAR(500);

-- The owner can now correct the details and apply again in the app.
UPDATE notification_template SET active = FALSE WHERE template_key = 'provider.rejected';
INSERT INTO notification_template (id, template_key, channel, locale, version, subject, body, variables, active, created_at) VALUES
    (gen_random_uuid(), 'provider.rejected', 'ANY', 'en', 2, 'Your business is not approved yet', 'Open Nobti to see why. You can correct it and apply again.', '[]', TRUE, now()),
    (gen_random_uuid(), 'provider.rejected', 'ANY', 'fr', 2, 'Votre commerce n''est pas encore validé', 'Ouvrez Nobti pour voir pourquoi. Vous pouvez corriger et refaire la demande.', '[]', TRUE, now()),
    (gen_random_uuid(), 'provider.rejected', 'ANY', 'es', 2, 'Tu negocio aún no está aprobado', 'Abre Nobti para ver por qué. Puedes corregirlo y volver a solicitarlo.', '[]', TRUE, now()),
    (gen_random_uuid(), 'provider.rejected', 'ANY', 'ar', 2, 'لم تتم الموافقة على نشاطك بعد', 'افتح نوبتي لمعرفة السبب. يمكنك التصحيح وتقديم الطلب من جديد.', '[]', TRUE, now());
