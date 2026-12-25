ALTER TABLE commande_sortie ADD COLUMN IF NOT EXISTS attente_le timestamptz;
CREATE INDEX IF NOT EXISTS commande_attente_fifo
    ON commande_sortie(client_id, entrepot_id, attente_le, id)
    WHERE statut = 'EN_LISTE_ATTENTE';
