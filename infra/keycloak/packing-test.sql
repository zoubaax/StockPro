-- Disposable tests only, after fefo-test.sql. These class names are fictional.
INSERT INTO compatibilite_danger VALUES ('TEST-B', 'TEST-A', false);
UPDATE article SET classe_danger='TEST-A' WHERE reference='FEFO-A';
UPDATE article SET classe_danger='TEST-B' WHERE reference='FEFO-B';
INSERT INTO lot(article_id, numero) SELECT id, 'TEST-B' FROM article WHERE reference='FEFO-B';
INSERT INTO stock(lot_id, emplacement_id, quantite)
SELECT l.id, e.id, 20 FROM lot l CROSS JOIN emplacement e
JOIN allee a ON a.id=e.allee_id
WHERE l.numero='TEST-B' AND a.code='FEFO' AND e.code='ONE';
