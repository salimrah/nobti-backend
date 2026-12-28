-- Opening hours and bookable times are local times of the provider.
ALTER TABLE provider ADD COLUMN time_zone VARCHAR(50) NOT NULL DEFAULT 'Africa/Casablanca';
