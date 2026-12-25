ALTER TABLE commande_sortie
    ADD COLUMN IF NOT EXISTS reserve_le timestamptz,
    ADD COLUMN IF NOT EXISTS expiration timestamptz,
    ADD COLUMN IF NOT EXISTS valide_le timestamptz,
    ADD COLUMN IF NOT EXISTS annule_le timestamptz;
CREATE INDEX IF NOT EXISTS commande_expiration ON commande_sortie(expiration)
    WHERE statut = 'RESERVEE';

-- Retain allocation history after cancellation. The order controls the hold lifecycle.
CREATE TABLE IF NOT EXISTS reservation (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ligne_id bigint NOT NULL REFERENCES ligne_commande,
    stock_id bigint NOT NULL REFERENCES stock,
    quantite integer NOT NULL CHECK (quantite > 0),
    UNIQUE (ligne_id, stock_id)
);
CREATE INDEX IF NOT EXISTS reservation_stock ON reservation(stock_id);
