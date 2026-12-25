-- Permanent assignments only. Temporary delegations have separate validity dates.
CREATE TABLE utilisateur (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    keycloak_sub varchar(255) NOT NULL UNIQUE,
    client_id bigint REFERENCES client,
    version bigint NOT NULL DEFAULT 0
);

CREATE TABLE affectation_entrepot (
    utilisateur_id bigint NOT NULL REFERENCES utilisateur,
    entrepot_id bigint NOT NULL REFERENCES entrepot,
    PRIMARY KEY (utilisateur_id, entrepot_id)
);
CREATE INDEX affectation_par_entrepot ON affectation_entrepot (entrepot_id);
