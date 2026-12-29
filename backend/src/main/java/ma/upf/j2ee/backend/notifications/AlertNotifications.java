package ma.upf.j2ee.backend.notifications;

import jakarta.ejb.*;
import jakarta.inject.Inject;
import jakarta.persistence.*;
import jakarta.json.*;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.logging.Logger;

@Singleton
@Startup
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class AlertNotifications {
    @Inject NotificationClient client;
    @PersistenceContext EntityManager em;
    private static final Logger LOG=Logger.getLogger(AlertNotifications.class.getName());
    private final java.util.Set<String> delivered = new java.util.HashSet<>();
    // Replaying persisted alerts is safe: the destination deduplicates event + recipient.
    @Schedule(hour="*",minute="*",second="*/5",persistent=false)
    public void synchronize() {
        try {
            String token=client.serviceToken();
            packing(token);
            inventory(token);
            businessEvents(token);
        } catch(RuntimeException failure) { LOG.log(java.util.logging.Level.WARNING, "Notification synchronization failed", failure); }
    }
    private void packing(String token) {
        var rows=em.createQuery("select p.id,u.keycloakSub from Colis p, Utilisateur u where p.alertedAt is not null and u.client=p.commande.client",Object[].class).getResultList();
        for(var row:rows) publish(token,"packing:"+row[0],(String)row[1],"Parcel released","Parcel #"+row[0]+" was released after a warehouse packing check.");
    }
    private void inventory(String token) {
        String base=System.getenv().getOrDefault("STOCKPRO_INVENTORY_URL","http://127.0.0.1:8093");
        for(int page=0;page<10000;page++) {
            var result=client.send(base+"/api/v1/inventory/alerts?page="+page+"&size=100","GET",token,null);
            if(result.statusCode()!=200) throw new IllegalStateException("Inventory alerts unavailable");
            JsonArray rows;
            try(var reader=Json.createReader(new StringReader(result.body()))) { rows=reader.readArray(); }
            for(var value:rows) {
                var alert=value.asJsonObject();
                var recipients=em.createQuery("select distinct u.keycloakSub from Utilisateur u join u.entrepots e where e.id=:id",String.class)
                    .setParameter("id",alert.getJsonNumber("warehouseId").longValue()).getResultList();
                for(String recipient:recipients) publish(token,"inventory:"+alert.getJsonNumber("id"),recipient,"Inventory alert",alert.getString("summary"));
            }
            if(rows.size()<100) break;
        }
    }
    private void businessEvents(String token) {
        for (var row : em.createQuery("select r.id, r.entrepot.id from Reception r", Object[].class).getResultList())
            warehouse(token, "reception:" + row[0], (Long) row[1], "Reception announced");
        for (var row : em.createQuery("select o.id, o.utilisateur.keycloakSub from CommandeSortie o", Object[].class).getResultList())
            publish(token, "order:" + row[0], (String) row[1], "Order submitted", "Order #" + row[0] + " was submitted.");
        for (var row : em.createQuery("select e.orderId, e.commande.utilisateur.keycloakSub from Expedition e", Object[].class).getResultList())
            publish(token, "shipment:" + row[0], (String) row[1], "Shipment dispatched", "Order #" + row[0] + " has shipped.");
        String inventory = System.getenv().getOrDefault("STOCKPRO_INVENTORY_URL", "http://127.0.0.1:8093");
        String billing = System.getenv().getOrDefault("STOCKPRO_BILLING_URL", "http://127.0.0.1:8094");
        for (int page = 0; ; page++) {
            var result = client.send(inventory + "/api/v1/inventory/anomalies?size=100&page=" + page, "GET", token, null);
            if (result.statusCode() != 200) break;
            try (var reader = Json.createReader(new StringReader(result.body()))) {
                var data = reader.readObject();
                for (var item : data.getJsonArray("items").getValuesAs(JsonObject.class))
                    warehouse(token, "anomaly:" + item.getString("eventId"), item.getJsonNumber("warehouseId").longValue(), "Anomaly reported");
                if (!data.getBoolean("more")) break;
            }
        }
        for (int page = 0; ; page++) {
            var result = client.send(billing + "/api/v1/billing/invoices?size=100&page=" + page, "GET", token, null);
            if (result.statusCode() != 200) break;
            try (var reader = Json.createReader(new StringReader(result.body()))) {
                var rows = reader.readArray();
                for (var invoice : rows.getValuesAs(JsonObject.class)) {
                    var users = em.createQuery("select u.keycloakSub from Utilisateur u where u.client.id=:id", String.class)
                        .setParameter("id", invoice.getJsonNumber("clientId").longValue()).getResultList();
                    for (String user : users)
                        publish(token, "invoice:" + invoice.getString("id"), user, "Invoice issued", "Your invoice for " + invoice.getString("periodStart") + " is available.");
                }
                if (rows.size() < 100) break;
            }
        }
    }

    private void warehouse(String token, String event, long warehouse, String title) {
        var users = em.createQuery("select u.keycloakSub from Utilisateur u join u.entrepots e where e.id=:id", String.class)
            .setParameter("id", warehouse).getResultList();
        for (String user : users)
            publish(token, event, user, title, title + " at warehouse #" + warehouse + ".");
    }

    private void publish(String token,String event,String recipient,String title,String message) {
        String key = event + ":" + recipient;
        if (delivered.contains(key)) return;
        var body=Json.createObjectBuilder().add("eventId",UUID.nameUUIDFromBytes(event.getBytes(StandardCharsets.UTF_8)).toString())
            .add("recipient",recipient).add("title",title).add("message",message).build();
        var response = client.notifications("", "POST", token, body.toString());
        if (response.statusCode()!=202) throw new IllegalStateException("Notification delivery failed");
        delivered.add(key);
        if (response.headers().firstValue("X-Notification-Created").isPresent())
            NotificationSocket.refresh(recipient);
    }
}
