-- Local billing projection. Missing information blocks ordering until provisioned.
CREATE TABLE IF NOT EXISTS solde_client (
    client_id bigint PRIMARY KEY REFERENCES client,
    factures_impayees integer NOT NULL CHECK (factures_impayees >= 0)
);

CREATE TABLE IF NOT EXISTS commande_sortie (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    demande uuid NOT NULL UNIQUE,
    client_id bigint NOT NULL REFERENCES client,
    entrepot_id bigint NOT NULL REFERENCES entrepot,
    utilisateur_id bigint NOT NULL REFERENCES utilisateur,
    cree_le timestamptz NOT NULL,
    statut varchar(32) NOT NULL,
    destinataire varchar(120) NOT NULL,
    rue varchar(200) NOT NULL,
    ville varchar(100) NOT NULL,
    code_postal varchar(20) NOT NULL,
    pays varchar(80) NOT NULL,
    transporteur varchar(120) NOT NULL,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS commande_client ON commande_sortie(client_id, id DESC);
CREATE TABLE IF NOT EXISTS ligne_commande (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    commande_id bigint NOT NULL REFERENCES commande_sortie,
    article_id bigint NOT NULL REFERENCES article,
    reference varchar(80) NOT NULL,
    designation varchar(200) NOT NULL,
    quantite integer NOT NULL CHECK (quantite > 0),
    UNIQUE (commande_id, article_id)
);
