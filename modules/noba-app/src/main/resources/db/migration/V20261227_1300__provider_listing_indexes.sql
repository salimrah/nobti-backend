-- Dropping provider.active also dropped the composite indexes built on it.
CREATE INDEX idx_provider_status_created ON provider(status, created_at DESC);
CREATE INDEX idx_provider_status_category ON provider(status, category, created_at DESC);
-- Covered by the index above: every category filter also filters on status.
DROP INDEX IF EXISTS idx_provider_category;
