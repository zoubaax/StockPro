-- Isolated F-08/F-11 fixture only. Use after demo.sql on a fresh database.
INSERT INTO article(client_id, reference, designation, longueur_mm, largeur_mm, hauteur_mm, poids_g)
SELECT id, ref, ref, 10, 10, 10, 50 FROM client CROSS JOIN (VALUES ('FEFO-A'), ('FEFO-B')) f(ref)
WHERE code = 'DEMO-A';
INSERT INTO lot(article_id, numero, dluo)
SELECT id, num, current_date + days FROM article CROSS JOIN
    (VALUES ('UNDATED', NULL), ('LATER', 10), ('FIRST', 3), ('EXPIRED', -2), ('BLOCKED', 1), ('REMOTE', 1), ('CUSTOMS', 1)) t(num, days)
WHERE reference = 'FEFO-A';
INSERT INTO zone(entrepot_id, code) SELECT id, 'FEFO' FROM entrepot WHERE code IN ('DEMO-A','DEMO-B');
INSERT INTO allee(zone_id, code) SELECT id, 'FEFO' FROM zone WHERE code='FEFO';
INSERT INTO emplacement(allee_id, code, type_emplacement, capacite_mm3, capacite_g, bloque)
SELECT a.id, slot, CASE WHEN slot='CUSTOMS' THEN 'SOUS_DOUANE' ELSE 'RESERVE' END, 1000000, 100000, slot='BLOCKED'
FROM allee a JOIN zone z ON z.id=a.zone_id JOIN entrepot e ON e.id=z.entrepot_id
CROSS JOIN (VALUES ('ONE'), ('TWO'), ('CUSTOMS'), ('BLOCKED'), ('REMOTE')) t(slot)
WHERE a.code='FEFO' AND (e.code='DEMO-B')=(slot='REMOTE');
INSERT INTO stock(lot_id, emplacement_id, quantite)
SELECT l.id, e.id, units FROM
    (VALUES ('FIRST','ONE',2),('FIRST','TWO',1),('LATER','ONE',4),('UNDATED','ONE',2),
            ('EXPIRED','ONE',20),('BLOCKED','BLOCKED',20),('REMOTE','REMOTE',20),('CUSTOMS','CUSTOMS',20)) t(num, slot, units)
JOIN lot l ON l.numero=num JOIN article p ON p.id=l.article_id AND p.reference='FEFO-A'
JOIN emplacement e ON e.code=slot JOIN allee a ON a.id=e.allee_id AND a.code='FEFO';

-- Put the second bin in an earlier aisle. The FEFO reservation order differs from the pick route.
INSERT INTO allee(zone_id, code)
SELECT z.id, 'A-01' FROM zone z JOIN entrepot e ON e.id=z.entrepot_id
WHERE e.code='DEMO-A' AND z.code='FEFO';
UPDATE emplacement e SET allee_id=target.id
FROM allee source JOIN allee target ON target.zone_id=source.zone_id
WHERE e.allee_id=source.id AND source.code='FEFO' AND target.code='A-01' AND e.code='TWO';
