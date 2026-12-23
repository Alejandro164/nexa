ALTER TABLE agenda_reuniones ADD COLUMN IF NOT EXISTS revision BIGINT DEFAULT 0;
UPDATE agenda_reuniones SET revision = 0 WHERE revision IS NULL;
ALTER TABLE agenda_reuniones ALTER COLUMN revision SET NOT NULL;
