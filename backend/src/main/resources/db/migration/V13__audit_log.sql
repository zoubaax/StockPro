CREATE TABLE IF NOT EXISTS audit_log (
    id bigserial PRIMARY KEY,
    actor_sub varchar(255) NOT NULL CHECK (length(trim(actor_sub)) > 0),
    event_action varchar(80) NOT NULL CHECK (length(trim(event_action)) > 0),
    entity_type varchar(120) NOT NULL CHECK (length(trim(entity_type)) > 0),
    entity_id bigint,
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    ip_address varchar(64) NOT NULL CHECK (length(trim(ip_address)) > 0)
);
CREATE INDEX IF NOT EXISTS audit_log_time_id ON audit_log(occurred_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS audit_log_actor_time ON audit_log(actor_sub, occurred_at DESC);

CREATE OR REPLACE FUNCTION reject_audit_log_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only';
END;
$$;
DROP TRIGGER IF EXISTS audit_log_immutable ON audit_log;
CREATE TRIGGER audit_log_immutable BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION reject_audit_log_mutation();
