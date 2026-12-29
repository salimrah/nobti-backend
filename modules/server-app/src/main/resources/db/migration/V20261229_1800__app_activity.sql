-- Permission to record what people do in the app. Without the internet address.
ALTER TABLE user_consents DROP CONSTRAINT user_consents_consent_type_check;
ALTER TABLE user_consents ADD CONSTRAINT user_consents_consent_type_check CHECK (consent_type IN
    ('privacy_policy', 'terms_of_service', 'marketing', 'data_processing', 'cookie_consent', 'app_statistics'));

-- Events that did not fit. More than zero means that the app and the backend do not fit together.
CREATE TABLE activity.refused_event (
    day   DATE NOT NULL,
    name  TEXT NOT NULL,
    count INT  NOT NULL,
    PRIMARY KEY (day, name)
);
