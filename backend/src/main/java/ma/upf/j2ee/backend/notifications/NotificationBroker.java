package ma.upf.j2ee.backend.notifications;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.jms.*;
import org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory;

@ApplicationScoped
public class NotificationBroker {
    private final ActiveMQConnectionFactory factory = new ActiveMQConnectionFactory(
            System.getenv().getOrDefault("STOCKPRO_ARTEMIS_URL", "tcp://127.0.0.1:61616"));
    private final String user = System.getenv().getOrDefault("STOCKPRO_ARTEMIS_USER", "stockpro");
    private final String password = System.getenv("STOCKPRO_ARTEMIS_PASSWORD");

    void publish(String body) {
        try (var context = factory.createContext(user, password, JMSContext.AUTO_ACKNOWLEDGE)) {
            context.createProducer().setDeliveryMode(DeliveryMode.PERSISTENT)
                    .send(context.createTopic("stockpro.business-events"), body);
        }
    }

    void refresh() {
        try (var context = factory.createContext(user, password, JMSContext.SESSION_TRANSACTED);
             var consumer = context.createConsumer(context.createQueue("stockpro.notification-refresh"))) {
            for (int i = 0; i < 100; i++) {
                String recipient = consumer.receiveBodyNoWait(String.class);
                if (recipient == null) break;
                NotificationSocket.refresh(recipient);
            }
            context.commit();
        }
    }

    @PreDestroy
    void close() {
        factory.close();
    }
}
