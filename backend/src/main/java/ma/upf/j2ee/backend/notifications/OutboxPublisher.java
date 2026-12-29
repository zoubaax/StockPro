package ma.upf.j2ee.backend.notifications;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Stateless
public class OutboxPublisher {
    @PersistenceContext private EntityManager em;
    @Inject private NotificationBroker broker;

    public void drainCore() {
        var rows = em.createNativeQuery("""
                select id,event_key,recipient,warehouse_id,client_id,title,message
                from notification_outbox order by id limit 100 for update skip locked
                """).getResultList();
        for (Object value : rows) {
            var row = (Object[]) value;
            publish((String) row[1], (String) row[2], (Long) row[3], (Long) row[4],
                    (String) row[5], (String) row[6]);
            em.createNativeQuery("delete from notification_outbox where id=:id")
                    .setParameter("id", row[0]).executeUpdate();
        }
    }

    public void publish(String key, String recipient, Long warehouse, Long client, String title, String message) {
        List<String> recipients;
        if (recipient != null) {
            recipients = List.of(recipient);
        } else if (warehouse != null) {
            recipients = em.createQuery("""
                    select distinct u.keycloakSub from Utilisateur u join u.entrepots e where e.id=:id
                    """, String.class).setParameter("id", warehouse).getResultList();
        } else {
            recipients = em.createQuery("""
                    select u.keycloakSub from Utilisateur u where u.client.id=:id
                    """, String.class).setParameter("id", client).getResultList();
        }
        UUID event = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        for (String sub : recipients) {
            broker.publish(Json.createObjectBuilder().add("eventId", event.toString())
                    .add("recipient", sub).add("title", title).add("message", message).build().toString());
        }
    }
}
