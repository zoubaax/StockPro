CREATE TABLE IF NOT EXISTS customs_hold (
    case_id uuid PRIMARY KEY,
    stock_id bigint NOT NULL REFERENCES stock,
    stock_version bigint NOT NULL,
    released_at timestamptz,
    destination_id bigint REFERENCES emplacement
);
CREATE UNIQUE INDEX IF NOT EXISTS customs_hold_active ON customs_hold(stock_id) WHERE released_at IS NULL;
