package ma.upf.j2ee.backend.orders;

import jakarta.annotation.Resource;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;
import jakarta.jms.*;

@Dependent
public class StockAvailable {
    @Inject private JMSContext jms;
    @Resource(lookup = "java:app/jms/StockAvailable")
    private Queue destination;

    // The managed JMS context enlists in the same JTA transaction as the stock change.
    public void publish(long client, long warehouse) {
        jms.createProducer().setProperty("clientId", client).setProperty("warehouseId", warehouse)
                .send(destination, "stock-available");
    }
}
