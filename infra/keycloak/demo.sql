-- Development only. Keep subjects aligned with stockpro-realm.json.
INSERT INTO client(code, raison_sociale) VALUES ('DEMO-A','Alpha'),('DEMO-B','Beta')
    ON CONFLICT (code) DO NOTHING;
INSERT INTO entrepot(code, nom) VALUES ('DEMO-A','Depot A'),('DEMO-B','Depot B')
    ON CONFLICT (code) DO NOTHING;
INSERT INTO utilisateur(keycloak_sub, client_id) VALUES
    ('aa3659df-b976-406f-b6a8-f5ddc4e046f7', NULL),
    ('e0cd66af-292e-4c50-96cb-730f128bc6c8', NULL),
    ('160b9c98-270d-420c-8b6e-983e3ad701c9', NULL),
    ('151375e9-31e8-4da9-83c0-e85db77051b8', NULL),
    ('d340800f-ad75-4999-ab22-9a91b7f51fce', NULL),
    ('0b83857d-6620-4f8f-8308-36f698def5e2', NULL),
    ('5b96ba38-fee8-4629-baa5-a490912bf083', (SELECT id FROM client WHERE code='DEMO-A'))
    ON CONFLICT (keycloak_sub) DO NOTHING;
INSERT INTO affectation_entrepot(utilisateur_id, entrepot_id)
    SELECT u.id, e.id FROM utilisateur u CROSS JOIN entrepot e
    WHERE e.code = 'DEMO-A' AND u.keycloak_sub IN (
        'e0cd66af-292e-4c50-96cb-730f128bc6c8', '160b9c98-270d-420c-8b6e-983e3ad701c9')
    ON CONFLICT DO NOTHING;

-- Demo clients start in good standing until billing events are available.
INSERT INTO solde_client(client_id, factures_impayees)
    SELECT id, 0 FROM client WHERE code IN ('DEMO-A','DEMO-B')
    ON CONFLICT (client_id) DO NOTHING;
