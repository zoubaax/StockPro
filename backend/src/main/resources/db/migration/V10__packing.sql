-- Populate from the instructor's rules. Missing pairs of different classes require review.
CREATE TABLE IF NOT EXISTS compatibilite_danger (
    classe_a varchar(32) NOT NULL,
    classe_b varchar(32) NOT NULL,
    compatible boolean NOT NULL,
    PRIMARY KEY (classe_a, classe_b),
    CHECK (classe_a = upper(trim(classe_a)) AND classe_b = upper(trim(classe_b))),
    CHECK (classe_a <> '' AND classe_b <> '')
);
CREATE UNIQUE INDEX IF NOT EXISTS danger_pair
    ON compatibilite_danger(least(classe_a, classe_b), greatest(classe_a, classe_b));

CREATE TABLE IF NOT EXISTS colis (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    commande_id bigint NOT NULL REFERENCES commande_sortie,
    poids_theorique bigint NOT NULL CHECK (poids_theorique > 0),
    poids_mesure bigint NOT NULL CHECK (poids_mesure > 0),
    controle_le timestamptz NOT NULL,
    controle_par bigint NOT NULL REFERENCES utilisateur,
    motif text,
    justification varchar(500),
    libere_par bigint REFERENCES utilisateur,
    libere_le timestamptz,
    alerte_le timestamptz,
    CHECK ((libere_le IS NULL AND libere_par IS NULL AND justification IS NULL AND alerte_le IS NULL)
        OR (libere_le IS NOT NULL AND libere_par IS NOT NULL AND motif IS NOT NULL
            AND justification IS NOT NULL AND length(trim(justification)) > 0))
);
CREATE INDEX IF NOT EXISTS colis_commande ON colis(commande_id);
CREATE TABLE IF NOT EXISTS contenu_colis (
    colis_id bigint NOT NULL REFERENCES colis,
    ligne_id bigint NOT NULL REFERENCES ligne_commande,
    quantite integer NOT NULL CHECK (quantite > 0),
    poids_g bigint NOT NULL CHECK (poids_g > 0),
    classe_danger varchar(32),
    PRIMARY KEY (colis_id, ligne_id)
);
