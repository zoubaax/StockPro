CREATE TABLE IF NOT EXISTS notification_outbox (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_key text NOT NULL UNIQUE,
    recipient text,
    warehouse_id bigint,
    client_id bigint,
    title text NOT NULL,
    message text NOT NULL,
    CHECK (num_nonnulls(recipient, warehouse_id, client_id) = 1)
);

CREATE OR REPLACE FUNCTION notify_reception() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO notification_outbox(event_key,warehouse_id,title,message)
    VALUES ('reception:' || NEW.id,NEW.entrepot_id,'Reception announced','Reception announced at warehouse #' || NEW.entrepot_id || '.') ON CONFLICT (event_key) DO NOTHING;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS notify_reception ON reception;
CREATE TRIGGER notify_reception AFTER INSERT ON reception
    FOR EACH ROW EXECUTE FUNCTION notify_reception();

CREATE OR REPLACE FUNCTION notify_order() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO notification_outbox(event_key,recipient,title,message)
    VALUES ('order:' || NEW.id,(SELECT keycloak_sub FROM utilisateur WHERE id=NEW.utilisateur_id),'Order submitted','Order #' || NEW.id || ' was submitted.') ON CONFLICT (event_key) DO NOTHING;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS notify_order ON commande_sortie;
CREATE TRIGGER notify_order AFTER INSERT ON commande_sortie
    FOR EACH ROW EXECUTE FUNCTION notify_order();

CREATE OR REPLACE FUNCTION notify_shipment() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO notification_outbox(event_key,recipient,title,message)
    VALUES ('shipment:' || NEW.commande_id,(SELECT u.keycloak_sub FROM commande_sortie o JOIN utilisateur u ON u.id=o.utilisateur_id WHERE o.id=NEW.commande_id),'Shipment dispatched','Order #' || NEW.commande_id || ' has shipped.') ON CONFLICT (event_key) DO NOTHING;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS notify_shipment ON expedition;
CREATE TRIGGER notify_shipment AFTER INSERT ON expedition
    FOR EACH ROW EXECUTE FUNCTION notify_shipment();

CREATE OR REPLACE FUNCTION notify_packing() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.alerte_le IS NULL AND NEW.alerte_le IS NOT NULL THEN
        INSERT INTO notification_outbox(event_key,client_id,title,message)
    VALUES ('packing:' || NEW.id,(SELECT client_id FROM commande_sortie WHERE id=NEW.commande_id),'Parcel released','Parcel #' || NEW.id || ' was released after a warehouse packing check.') ON CONFLICT (event_key) DO NOTHING;
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS notify_packing ON colis;
CREATE TRIGGER notify_packing AFTER UPDATE OF alerte_le ON colis
    FOR EACH ROW EXECUTE FUNCTION notify_packing();
