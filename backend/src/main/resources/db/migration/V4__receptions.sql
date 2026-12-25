-- Operational eligibility is per warehouse. Keycloak still authorizes the caller.
ALTER TABLE affectation_entrepot ADD COLUMN IF NOT EXISTS reception boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS reception (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reference varchar(80) NOT NULL,
    entrepot_id bigint NOT NULL REFERENCES entrepot,
    client_id bigint NOT NULL REFERENCES client,
    operateur_id bigint REFERENCES utilisateur,
    arrivee_prevue date NOT NULL,
    annonce_le timestamptz NOT NULL,
    annonce_par varchar(255) NOT NULL,
    controle_le timestamptz,
    controle_par varchar(255),
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (entrepot_id, reference),
    CHECK ((controle_le IS NULL) = (controle_par IS NULL))
);
CREATE INDEX IF NOT EXISTS reception_operateur ON reception(operateur_id, id DESC);

CREATE TABLE IF NOT EXISTS ligne_reception (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reception_id bigint NOT NULL REFERENCES reception,
    lot_id bigint NOT NULL REFERENCES lot,
    attendue integer NOT NULL CHECK (attendue > 0),
    stockage varchar(16) NOT NULL CHECK (stockage IN ('RESERVE','PICKING','FROID','SOUS_DOUANE')),
    recue integer CHECK (recue >= 0),
    refusee integer CHECK (refusee BETWEEN 0 AND recue),
    motif varchar(500),
    UNIQUE (reception_id, lot_id),
    CHECK ((recue IS NULL) = (refusee IS NULL)),
    CHECK (recue IS NULL OR (recue = attendue AND refusee = 0) OR coalesce(length(trim(motif)),0)>0)
);
ALTER TABLE mouvement_stock ADD COLUMN IF NOT EXISTS ligne_reception_id bigint REFERENCES ligne_reception;
CREATE UNIQUE INDEX IF NOT EXISTS entree_reception_unique ON mouvement_stock(ligne_reception_id, destination_id)
    WHERE ligne_reception_id IS NOT NULL;
