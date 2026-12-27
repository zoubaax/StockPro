CREATE TABLE IF NOT EXISTS cycle_count (
    event_id uuid PRIMARY KEY,
    warehouse_id bigint NOT NULL CHECK (warehouse_id > 0),
    location_id bigint NOT NULL CHECK (location_id > 0),
    article_id bigint NOT NULL CHECK (article_id > 0),
    expected_quantity integer NOT NULL CHECK (expected_quantity >= 0),
    counted_quantity integer NOT NULL CHECK (counted_quantity >= 0),
    difference integer GENERATED ALWAYS AS (counted_quantity - expected_quantity) STORED,
    actor_sub varchar(255) NOT NULL CHECK (length(trim(actor_sub)) > 0),
    observed_at timestamptz NOT NULL,
    received_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS cycle_count_location_time ON cycle_count(warehouse_id, location_id, received_at DESC);

CREATE TABLE IF NOT EXISTS inventory_anomaly (
    event_id uuid PRIMARY KEY,
    warehouse_id bigint NOT NULL CHECK (warehouse_id > 0),
    location_id bigint CHECK (location_id IS NULL OR location_id > 0),
    article_id bigint CHECK (article_id IS NULL OR article_id > 0),
    anomaly_type varchar(32) NOT NULL CHECK (anomaly_type IN ('CASSE','ECART','EMPLACEMENT_VIDE')),
    description varchar(500) NOT NULL CHECK (length(trim(description)) > 0),
    actor_sub varchar(255) NOT NULL CHECK (length(trim(actor_sub)) > 0),
    observed_at timestamptz NOT NULL,
    received_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    status varchar(32) NOT NULL DEFAULT 'DECLAREE'
);
ALTER TABLE inventory_anomaly ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
ALTER TABLE inventory_anomaly ADD COLUMN IF NOT EXISTS updated_at timestamptz;
ALTER TABLE inventory_anomaly ADD COLUMN IF NOT EXISTS resolution_note varchar(500);
ALTER TABLE inventory_anomaly ADD COLUMN IF NOT EXISTS closed_by varchar(255);
ALTER TABLE inventory_anomaly ADD COLUMN IF NOT EXISTS closed_at timestamptz;
ALTER TABLE inventory_anomaly DROP CONSTRAINT IF EXISTS inventory_anomaly_status_check;
ALTER TABLE inventory_anomaly ADD CONSTRAINT inventory_anomaly_status_check
    CHECK (status IN ('DECLAREE','EN_VERIFICATION','CORRIGEE','REJETEE','CLOTUREE'));
CREATE INDEX IF NOT EXISTS inventory_anomaly_location_time
    ON inventory_anomaly(warehouse_id, location_id, received_at DESC);

CREATE TABLE IF NOT EXISTS anomaly_transition (
    id bigserial PRIMARY KEY,
    anomaly_id uuid NOT NULL REFERENCES inventory_anomaly(event_id),
    from_status varchar(32) NOT NULL,
    to_status varchar(32) NOT NULL,
    actor_sub varchar(255) NOT NULL CHECK (length(trim(actor_sub)) > 0),
    note varchar(500) NOT NULL CHECK (length(trim(note)) > 0),
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS anomaly_transition_history ON anomaly_transition(anomaly_id, occurred_at, id);
