-- stockpro_core only. Quantities are whole units, dimensions in mm, weights in g.
CREATE TABLE client (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code varchar(40) NOT NULL UNIQUE,
    raison_sociale varchar(160) NOT NULL,
    version bigint NOT NULL DEFAULT 0
);

-- Current terms only. One contract at most per client.
CREATE TABLE contrat_client (
    client_id bigint PRIMARY KEY REFERENCES client,
    max_emplacements integer NOT NULL CHECK (max_emplacements > 0),
    version bigint NOT NULL DEFAULT 0
);

CREATE TABLE famille_article (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    libelle varchar(100) NOT NULL UNIQUE
);

CREATE TABLE article (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    client_id bigint NOT NULL REFERENCES client,
    famille_id bigint REFERENCES famille_article,
    reference varchar(80) NOT NULL,
    designation varchar(200) NOT NULL,
    longueur_mm integer NOT NULL CHECK (longueur_mm > 0),
    largeur_mm integer NOT NULL CHECK (largeur_mm > 0),
    hauteur_mm integer NOT NULL CHECK (hauteur_mm > 0),
    poids_g bigint NOT NULL CHECK (poids_g > 0),
    classe_danger varchar(32),
    archive_le timestamptz,
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (client_id, reference)
);

CREATE TABLE lot (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    article_id bigint NOT NULL REFERENCES article,
    numero varchar(80) NOT NULL,
    dluo date,
    origine varchar(2),
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (article_id, numero)
);
CREATE INDEX lot_fefo ON lot (article_id, dluo, id);

CREATE TABLE entrepot (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code varchar(40) NOT NULL UNIQUE,
    nom varchar(120) NOT NULL,
    version bigint NOT NULL DEFAULT 0
);

CREATE TABLE zone (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entrepot_id bigint NOT NULL REFERENCES entrepot,
    code varchar(40) NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (entrepot_id, code)
);

CREATE TABLE allee (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    zone_id bigint NOT NULL REFERENCES zone,
    code varchar(40) NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (zone_id, code)
);

CREATE TABLE emplacement (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    allee_id bigint NOT NULL REFERENCES allee,
    code varchar(40) NOT NULL,
    type_emplacement varchar(16) NOT NULL
        CHECK (type_emplacement IN ('PICKING','RESERVE','FROID','SOUS_DOUANE')),
    capacite_mm3 bigint NOT NULL CHECK (capacite_mm3 > 0),
    capacite_g bigint NOT NULL CHECK (capacite_g > 0),
    bloque boolean NOT NULL DEFAULT false,
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (allee_id, code)
);

CREATE TABLE stock (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    lot_id bigint NOT NULL REFERENCES lot,
    emplacement_id bigint NOT NULL REFERENCES emplacement,
    quantite integer NOT NULL CHECK (quantite >= 0),
    reservee integer NOT NULL DEFAULT 0 CHECK (reservee BETWEEN 0 AND quantite),
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (lot_id, emplacement_id)
);
CREATE INDEX stock_par_emplacement ON stock (emplacement_id);

-- Only confirmed movements belong here. Corrections are new movements.
CREATE TABLE mouvement_stock (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    lot_id bigint NOT NULL REFERENCES lot,
    type_mouvement varchar(16) NOT NULL,
    source_id bigint REFERENCES emplacement,
    destination_id bigint REFERENCES emplacement,
    quantite integer NOT NULL CHECK (quantite > 0),
    auteur_sub varchar(255) NOT NULL,
    valide_le timestamptz NOT NULL DEFAULT current_timestamp,
    CHECK (
        (type_mouvement = 'ENTREE' AND source_id IS NULL AND destination_id IS NOT NULL)
        OR (type_mouvement = 'SORTIE' AND source_id IS NOT NULL AND destination_id IS NULL)
        OR (type_mouvement = 'TRANSFERT' AND source_id IS NOT NULL
            AND destination_id IS NOT NULL AND source_id <> destination_id)
    )
);
CREATE INDEX mouvement_historique ON mouvement_stock (lot_id, valide_le DESC, id DESC);

CREATE FUNCTION refuser_modification_mouvement() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Un mouvement validé est immuable' USING ERRCODE = '23514';
END;
$$;
CREATE TRIGGER mouvement_immuable BEFORE UPDATE OR DELETE OR TRUNCATE ON mouvement_stock
    FOR EACH STATEMENT EXECUTE FUNCTION refuser_modification_mouvement();

CREATE TABLE document_article (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    article_id bigint NOT NULL REFERENCES article,
    cle_stockage uuid NOT NULL UNIQUE,
    nom_original varchar(255) NOT NULL,
    type_mime varchar(32) NOT NULL CHECK (type_mime IN ('application/pdf','image/jpeg','image/png')),
    taille_octets integer NOT NULL CHECK (taille_octets BETWEEN 1 AND 10485760),
    cree_le timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE INDEX document_par_article ON document_article (article_id);
