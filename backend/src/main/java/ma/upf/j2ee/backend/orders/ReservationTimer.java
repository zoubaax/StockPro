package ma.upf.j2ee.backend.orders;

import jakarta.ejb.*;
import jakarta.inject.Inject;
import ma.upf.j2ee.backend.domain.CommandeSortie;
import jakarta.persistence.*;
import java.time.Instant;

import static ma.upf.j2ee.backend.domain.CommandeSortie.Statut.RESERVEE;

@Stateless
public class ReservationTimer {
    @PersistenceContext private EntityManager em;
    @Inject private ReservationRelease releases;
    @jakarta.annotation.Resource private SessionContext context;

    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public void expire(long id) {
        var order = em.find(CommandeSortie.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (order != null && order.getStatut() == RESERVEE && !order.getExpiration().isAfter(Instant.now())) {
            releases.release(order);
        }
    }

    @Schedule(hour = "*", minute = "*", second = "0", persistent = false)
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    void expireReservations() {
        var due = em.createQuery("""
                select c.id from CommandeSortie c where c.statut = :status and c.expiration <= :now
                order by c.expiration, c.id
                """, Long.class).setParameter("status", RESERVEE).setParameter("now", Instant.now())
                .setMaxResults(200).getResultList();
        var worker = context.getBusinessObject(ReservationTimer.class);
        due.forEach(worker::expire);
    }
}
