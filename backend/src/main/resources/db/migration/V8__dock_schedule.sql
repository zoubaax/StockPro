ALTER TABLE reception
    ADD COLUMN IF NOT EXISTS quai varchar(24),
    ADD COLUMN IF NOT EXISTS debut_quai timestamptz,
    ADD COLUMN IF NOT EXISTS fin_quai timestamptz,
    ADD COLUMN IF NOT EXISTS transporteur varchar(120),
    ADD COLUMN IF NOT EXISTS email_transporteur varchar(254),
    ADD COLUMN IF NOT EXISTS rappel_envoye timestamptz;

CREATE INDEX IF NOT EXISTS reception_planning ON reception(entrepot_id, quai, debut_quai)
    WHERE controle_le IS NULL AND quai IS NOT NULL;
CREATE INDEX IF NOT EXISTS reception_rappel ON reception(debut_quai)
    WHERE controle_le IS NULL AND rappel_envoye IS NULL AND debut_quai IS NOT NULL;
