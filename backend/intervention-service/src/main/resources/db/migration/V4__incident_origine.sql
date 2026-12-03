ALTER TABLE intervention ADD COLUMN IF NOT EXISTS incident_id bigint;
CREATE INDEX IF NOT EXISTS idx_intervention_incident ON intervention (incident_id);
