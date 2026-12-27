CREATE TABLE IF NOT EXISTS delegation_entrepot (
    id bigserial PRIMARY KEY,
    version bigint NOT NULL DEFAULT 0,
    delegant_id bigint NOT NULL REFERENCES utilisateur(id),
    delegue_id bigint NOT NULL REFERENCES utilisateur(id),
    entrepot_id bigint NOT NULL REFERENCES entrepot(id),
    commence_le timestamptz NOT NULL,
    expire_le timestamptz NOT NULL,
    revoque_le timestamptz,
    CHECK (delegant_id <> delegue_id),
    CHECK (expire_le > commence_le),
    CHECK (expire_le <= commence_le + interval '30 days'),
    CHECK (revoque_le IS NULL OR revoque_le >= commence_le)
);
CREATE INDEX IF NOT EXISTS delegation_active_by_user ON delegation_entrepot(delegue_id, entrepot_id, expire_le)
    WHERE revoque_le IS NULL;
CREATE INDEX IF NOT EXISTS delegation_owner_history ON delegation_entrepot(delegant_id, commence_le DESC, id DESC);
