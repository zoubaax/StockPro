package ma.upf.j2ee.backend.packing;

import jakarta.ejb.*;
import jakarta.jms.*;
import jakarta.persistence.*;

@JMSDestinationDefinition(name = "java:app/jms/PackingRelease",
        interfaceName = "jakarta.jms.Queue", destinationName = "StockProPackingRelease")
@MessageDriven(activationConfig = {
        @ActivationConfigProperty(propertyName = "destinationLookup", propertyValue = "java:app/jms/PackingRelease"),
        @ActivationConfigProperty(propertyName = "destinationType", propertyValue = "jakarta.jms.Queue")
})
public class PackingAlertConsumer implements MessageListener {
    @PersistenceContext private EntityManager em;

    @Override
    public void onMessage(Message message) {
        try {
            em.createNativeQuery("""
                    update colis set alerte_le=current_timestamp
                    where id=:id and libere_le is not null and alerte_le is null
                    """).setParameter("id", message.getLongProperty("parcelId")).executeUpdate();
        } catch (JMSException failure) {
            throw new EJBException(failure);
        }
    }
}
