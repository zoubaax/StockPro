-- Read model for inventory-service events. The upstream event ID prevents duplicate ingestion.
CREATE TABLE IF NOT EXISTS inventory_history (
    event_id uuid PRIMARY KEY,
    kind varchar(12) NOT NULL CHECK (kind IN ('INVENTAIRE', 'ANOMALIE')),
    lot_id bigint NOT NULL REFERENCES lot,
    emplacement_id bigint NOT NULL REFERENCES emplacement,
    quantity integer,
    occurred_at timestamptz NOT NULL
);
CREATE INDEX IF NOT EXISTS inventory_history_lot ON inventory_history (lot_id, occurred_at DESC);

CREATE OR REPLACE VIEW article_history AS
    SELECT m.id::text AS event_id, m.type_mouvement AS kind, m.lot_id, m.source_id,
           m.destination_id, m.quantite, m.valide_le AS occurred_at
      FROM mouvement_stock m
    UNION ALL
    SELECT event_id::text, kind, lot_id, emplacement_id, NULL::bigint, quantity, occurred_at
      FROM inventory_history;
