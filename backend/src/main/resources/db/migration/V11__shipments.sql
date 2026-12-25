-- A shipment covers all parcels in one packed order. Keep the originally requested
-- carrier on commande_sortie even if the dispatch carrier changes.
CREATE TABLE IF NOT EXISTS expedition (
    commande_id bigint PRIMARY KEY REFERENCES commande_sortie,
    transporteur varchar(120) NOT NULL CHECK (length(trim(transporteur)) > 0),
    numero_suivi varchar(120) NOT NULL CHECK (length(trim(numero_suivi)) > 0),
    depart_le timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    confirme_par bigint NOT NULL REFERENCES utilisateur
);
CREATE UNIQUE INDEX IF NOT EXISTS expedition_suivi
    ON expedition(lower(transporteur), lower(numero_suivi));
CREATE INDEX IF NOT EXISTS expedition_depart ON expedition(depart_le DESC, commande_id DESC);
