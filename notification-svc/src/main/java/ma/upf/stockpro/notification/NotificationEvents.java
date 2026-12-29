package ma.upf.stockpro.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.jms.Session;
import jakarta.validation.Validator;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.stereotype.Component;

@Component
class NotificationEvents {
    private final NotificationController notifications;
    private final Validator validator;
    private final ObjectMapper json;

    NotificationEvents(NotificationController notifications, Validator validator, ObjectMapper json) {
        this.notifications = notifications;
        this.validator = validator;
        this.json = json;
    }

    @JmsListener(destination = "stockpro.business-events::stockpro.notification-events")
    void receive(String body, Session session) throws Exception {
        var event = json.readValue(body, NotificationController.Input.class);
        if (event == null || !validator.validate(event).isEmpty())
            throw new IllegalArgumentException("Invalid notification event");

        notifications.publish(event);
        // Send the refresh signal in the same broker transaction as the acknowledgment.
        try (var producer = session.createProducer(session.createQueue("stockpro.notification-refresh"))) {
            producer.send(session.createTextMessage(event.recipient()));
        }
    }
}
