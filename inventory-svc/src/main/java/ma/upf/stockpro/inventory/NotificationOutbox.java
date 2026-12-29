package ma.upf.stockpro.inventory;

import java.util.List;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@DependsOnDatabaseInitialization
@RequestMapping("/api/v1/inventory/notification-outbox")
class NotificationOutbox {
    private final JdbcTemplate db;

    NotificationOutbox(JdbcTemplate db) {
        this.db = db;
    }

    @jakarta.annotation.PostConstruct
    void initialize() {
        db.execute("""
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
            
            CREATE OR REPLACE FUNCTION notify_anomaly() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN
                INSERT INTO notification_outbox(event_key,warehouse_id,title,message)
                VALUES ('anomaly:' || NEW.event_id,NEW.warehouse_id,'Anomaly reported','Anomaly reported at warehouse #' || NEW.warehouse_id || '.') ON CONFLICT (event_key) DO NOTHING;
                RETURN NEW;
            END;
            $$;
            DROP TRIGGER IF EXISTS notify_anomaly ON inventory_anomaly;
            CREATE TRIGGER notify_anomaly AFTER INSERT ON inventory_anomaly
                FOR EACH ROW EXECUTE FUNCTION notify_anomaly();
            
            CREATE OR REPLACE FUNCTION notify_inventory_alert() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN
                INSERT INTO notification_outbox(event_key,warehouse_id,title,message)
                VALUES ('inventory:' || NEW.id,NEW.warehouse_id,'Inventory alert',NEW.summary) ON CONFLICT (event_key) DO NOTHING;
                RETURN NEW;
            END;
            $$;
            DROP TRIGGER IF EXISTS notify_inventory_alert ON inventory_alert;
            CREATE TRIGGER notify_inventory_alert AFTER INSERT ON inventory_alert
                FOR EACH ROW EXECUTE FUNCTION notify_inventory_alert();
            """);
    }

    record Event(long id, String eventKey, String recipient, Long warehouseId, Long clientId,
                 String title, String message) {}

    @GetMapping
    List<Event> pending() {
        return db.query("""
                select id,event_key,recipient,warehouse_id,client_id,title,message
                from notification_outbox order by id limit 100
                """, (row, index) -> new Event(row.getLong("id"), row.getString("event_key"),
                row.getString("recipient"), row.getObject("warehouse_id", Long.class),
                row.getObject("client_id", Long.class), row.getString("title"), row.getString("message")));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void acknowledge(@PathVariable long id) {
        db.update("delete from notification_outbox where id=?", id);
    }
}
