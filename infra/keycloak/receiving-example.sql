-- Optional local example. No stock or movement is created until a receipt is confirmed.
INSERT INTO article(client_id, reference, designation, longueur_mm, largeur_mm, hauteur_mm, poids_g)
    SELECT id, 'DEMO-IN', 'Demo carton', 200, 150, 100, 500 FROM client WHERE code='DEMO-A'
    ON CONFLICT (client_id, reference) DO NOTHING;
INSERT INTO lot(article_id, numero)
    SELECT a.id, 'DEMO-LOT' FROM article a JOIN client c ON c.id=a.client_id
    WHERE c.code='DEMO-A' AND a.reference='DEMO-IN'
    ON CONFLICT (article_id, numero) DO NOTHING;
INSERT INTO zone(entrepot_id, code)
    SELECT id, 'DEMO-Z' FROM entrepot WHERE code='DEMO-A'
    ON CONFLICT (entrepot_id, code) DO NOTHING;
INSERT INTO allee(zone_id, code)
    SELECT z.id, 'DEMO-A1' FROM zone z JOIN entrepot e ON e.id=z.entrepot_id
    WHERE e.code='DEMO-A' AND z.code='DEMO-Z'
    ON CONFLICT (zone_id, code) DO NOTHING;
INSERT INTO emplacement(allee_id, code, type_emplacement, capacite_mm3, capacite_g)
    SELECT a.id, 'DEMO-R1', 'RESERVE', 1000000000, 100000 FROM allee a
    JOIN zone z ON z.id=a.zone_id JOIN entrepot e ON e.id=z.entrepot_id
    WHERE e.code='DEMO-A' AND z.code='DEMO-Z' AND a.code='DEMO-A1'
    ON CONFLICT (allee_id, code) DO NOTHING;
