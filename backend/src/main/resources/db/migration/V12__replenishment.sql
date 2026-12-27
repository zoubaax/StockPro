ALTER TABLE article ADD COLUMN IF NOT EXISTS seuil_reapprovisionnement integer NOT NULL DEFAULT 0
    CHECK (seuil_reapprovisionnement >= 0);
