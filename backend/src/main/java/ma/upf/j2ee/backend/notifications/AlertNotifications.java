package ma.upf.j2ee.backend.notifications;

import jakarta.ejb.*;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import java.io.StringReader;
import java.util.logging.Level;
import java.util.logging.Logger;

@Singleton
@Startup
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class AlertNotifications {
    @Inject NotificationClient client;
    @Inject NotificationBroker broker;
    @EJB OutboxPublisher publisher;

    private static final Logger LOG = Logger.getLogger(AlertNotifications.class.getName());
    private static final String INVENTORY = System.getenv().getOrDefault("STOCKPRO_INVENTORY_URL", "http://127.0.0.1:8093");
    private static final String BILLING = System.getenv().getOrDefault("STOCKPRO_BILLING_URL", "http://127.0.0.1:8094");

    @Schedule(hour="*", minute="*", second="*/5", persistent=false)
    public void synchronize() {
        retry("core", publisher::drainCore);
        retry("inventory", () -> drainRemote(INVENTORY + "/api/v1/inventory/notification-outbox"));
        retry("billing", () -> drainRemote(BILLING + "/api/v1/billing/notification-outbox"));
        retry("live updates", broker::refresh);
    }

    private void drainRemote(String url) {
        String token = client.serviceToken();
        var response = client.send(url, "GET", token, null);
        if (response.statusCode() != 200) throw new IllegalStateException("Outbox HTTP " + response.statusCode());
        try (var reader = Json.createReader(new StringReader(response.body()))) {
            for (var row : reader.readArray().getValuesAs(JsonObject.class)) {
                publisher.publish(row.getString("eventKey"), row.getString("recipient", null),
                        optionalId(row, "warehouseId"), optionalId(row, "clientId"),
                        row.getString("title"), row.getString("message"));
                var ack = client.send(url + "/" + row.getJsonNumber("id").longValue(), "DELETE", token, null);
                if (ack.statusCode() != 204) throw new IllegalStateException("Outbox acknowledgment HTTP " + ack.statusCode());
            }
        }
    }

    private static Long optionalId(JsonObject row, String field) {
        return !row.containsKey(field) || row.isNull(field) ? null : row.getJsonNumber(field).longValue();
    }

    private void retry(String source, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Notification relay will retry " + source, failure);
        }
    }
}
