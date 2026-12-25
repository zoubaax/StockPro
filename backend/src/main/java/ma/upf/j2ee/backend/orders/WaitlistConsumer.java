package ma.upf.j2ee.backend.orders;

import jakarta.ejb.*;
import jakarta.inject.Inject;
import jakarta.jms.*;

@JMSDestinationDefinition(name = "java:app/jms/StockAvailable",
        interfaceName = "jakarta.jms.Queue", destinationName = "StockProStockAvailable")
@MessageDriven(activationConfig = {
        @ActivationConfigProperty(propertyName = "destinationLookup", propertyValue = "java:app/jms/StockAvailable"),
        @ActivationConfigProperty(propertyName = "destinationType", propertyValue = "jakarta.jms.Queue")
})
public class WaitlistConsumer implements MessageListener {
    @Inject private Waitlist queue;

    @Override
    public void onMessage(Message message) {
        try {
            queue.promote(message.getLongProperty("clientId"), message.getLongProperty("warehouseId"));
        } catch (JMSException e) {
            throw new EJBException(e);
        }
    }
}
