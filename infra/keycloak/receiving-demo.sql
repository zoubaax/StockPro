-- Example contractual terms until the instructor provides the real limits.
INSERT INTO contrat_client(client_id, max_emplacements)
    SELECT id, 100 FROM client WHERE code IN ('DEMO-A','DEMO-B')
    ON CONFLICT (client_id) DO NOTHING;

UPDATE affectation_entrepot a SET reception=true, preparation=true
FROM utilisateur u, entrepot e
WHERE a.utilisateur_id=u.id AND a.entrepot_id=e.id AND e.code='DEMO-A'
  AND u.keycloak_sub='160b9c98-270d-420c-8b6e-983e3ad701c9';
