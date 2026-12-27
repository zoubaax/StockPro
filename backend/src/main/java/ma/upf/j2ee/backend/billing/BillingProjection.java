package ma.upf.j2ee.backend.billing;

import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Stateless
public class BillingProjection {
    @PersistenceContext(unitName="stockpro") private EntityManager em;

    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public void store(long clientId, int unpaidInvoices) {
        em.createNativeQuery("""
                insert into solde_client(client_id,factures_impayees) values(?1,?2)
                on conflict(client_id) do update set factures_impayees=excluded.factures_impayees
                """).setParameter(1, clientId).setParameter(2, unpaidInvoices).executeUpdate();
    }
}
