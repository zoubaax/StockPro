ALTER TABLE affectation_entrepot ADD COLUMN IF NOT EXISTS preparation boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS vague (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entrepot_id bigint NOT NULL REFERENCES entrepot,
    preparateur_id bigint NOT NULL REFERENCES utilisateur,
    cree_le timestamptz NOT NULL,
    terminee_le timestamptz,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS vague_active ON vague(preparateur_id) WHERE terminee_le IS NULL;
CREATE INDEX IF NOT EXISTS vague_site ON vague(entrepot_id, id DESC);
ALTER TABLE commande_sortie ADD COLUMN IF NOT EXISTS vague_id bigint REFERENCES vague;
CREATE INDEX IF NOT EXISTS commande_vague ON commande_sortie(vague_id);
ALTER TABLE reservation ADD COLUMN IF NOT EXISTS sortie_id bigint UNIQUE REFERENCES mouvement_stock;
