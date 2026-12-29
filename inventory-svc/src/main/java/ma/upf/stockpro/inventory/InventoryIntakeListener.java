package ma.upf.stockpro.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class InventoryIntakeListener {
    private final JdbcClient db;
    private final ObjectMapper json;

    public InventoryIntakeListener(JdbcClient db, ObjectMapper json) { this.db = db; this.json = json; }

    @JmsListener(destination = "inventory.intake")
    @Transactional
    public void receive(String payload) throws Exception {
        JsonNode envelope = json.readTree(payload);
        JsonNode data = envelope.path("data");
        if ("COUNT".equals(envelope.path("kind").asText())) saveCount(data);
        else if ("ANOMALY".equals(envelope.path("kind").asText())) saveAnomaly(data);
        else throw new IllegalArgumentException("Unknown inventory event kind.");
    }

    private void saveCount(JsonNode event) {
        int inserted = db.sql("""
                insert into cycle_count(event_id,warehouse_id,location_id,article_id,expected_quantity,
                    counted_quantity,actor_sub,observed_at)
                values(:event,:warehouse,:location,:article,:expected,:counted,:actor,:observed)
                on conflict(event_id) do nothing
                """).param("event", UUID.fromString(event.path("eventId").asText()))
                .param("warehouse", event.path("warehouseId").asLong()).param("location", event.path("locationId").asLong())
                .param("article", event.path("articleId").asLong()).param("expected", event.path("expectedQuantity").asInt())
                .param("counted", event.path("countedQuantity").asInt()).param("actor", event.path("actorSub").asText())
                .param("observed", java.sql.Timestamp.from(Instant.parse(event.path("observedAt").asText()))).update();
        int expected = event.path("expectedQuantity").asInt();
        int counted = event.path("countedQuantity").asInt();
        long difference = Math.abs((long) counted - expected);
        boolean critical = expected == 0 ? difference > 0 : difference / (double) expected > 0.02;
        if (inserted == 1 && critical) {
            String variance = expected == 0 ? "undefined (expected quantity was zero)"
                    : String.format(java.util.Locale.ROOT, "%.2f%%", 100.0 * difference / expected);
            String summary = "Cycle count variance " + variance + ": expected " + expected + ", counted " + counted + ".";
            db.sql("""
                    insert into inventory_alert(alert_type,source_event_id,warehouse_id,summary,observed_at)
                    values('CRITICAL_VARIANCE',:event,:warehouse,:summary,:observed) on conflict do nothing
                    """).param("event", UUID.fromString(event.path("eventId").asText()))
                    .param("warehouse", event.path("warehouseId").asLong()).param("summary", summary)
                    .param("observed", java.sql.Timestamp.from(Instant.parse(event.path("observedAt").asText()))).update();
        }
    }

    private void saveAnomaly(JsonNode event) {
        db.sql("""
                insert into inventory_anomaly(event_id,warehouse_id,location_id,article_id,anomaly_type,
                    description,actor_sub,observed_at)
                values(:event,:warehouse,:location,:article,:type,:description,:actor,:observed)
                on conflict(event_id) do nothing
                """).param("event", UUID.fromString(event.path("eventId").asText()))
                .param("warehouse", event.path("warehouseId").asLong())
                .param("location", event.path("locationId").isNull() ? null : event.path("locationId").asLong())
                .param("article", event.path("articleId").isNull() ? null : event.path("articleId").asLong())
                .param("type", event.path("type").asText()).param("description", event.path("description").asText())
                .param("actor", event.path("actorSub").asText())
                .param("observed", java.sql.Timestamp.from(Instant.parse(event.path("observedAt").asText()))).update();
    }
}
