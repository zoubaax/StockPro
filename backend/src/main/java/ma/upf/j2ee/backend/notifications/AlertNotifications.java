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
    // Replaying persisted alerts is safe: the destination deduplicates event + recipient.
    @Schedule(hour="*",minute="*",second="15",persistent=false)
    public void synchronize() {
        try {
            String token=client.serviceToken();
            packing(token);
            inventory(token);
        } catch(RuntimeException failure) { LOG.warning("Notification synchronization failed; persisted alerts will be retried next minute."); }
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
    private void publish(String token,String event,String recipient,String title,String message) {
        var body=Json.createObjectBuilder().add("eventId",UUID.nameUUIDFromBytes(event.getBytes(StandardCharsets.UTF_8)).toString())
            .add("recipient",recipient).add("title",title).add("message",message).build();
        if(client.notifications("","POST",token,body.toString()).statusCode()!=202) throw new IllegalStateException("Notification delivery failed");
    }
}
