package ma.upf.j2ee.backend.orders;

import jakarta.enterprise.context.Dependent;
import jakarta.persistence.*;
import ma.upf.j2ee.backend.domain.*;
import java.time.Instant;


@Dependent
class ReservationRelease {
    @PersistenceContext private EntityManager em;

    void release(CommandeSortie order) {
        var holds = em.createQuery("""
                select r from Reservation r where r.ligne.commande = :order order by r.stock.id
                """, Reservation.class).setParameter("order", order).getResultList();
        for (var hold : holds) {
            em.find(Stock.class, hold.getStock().getId(), LockModeType.PESSIMISTIC_WRITE);
            hold.liberer();
        }
        order.annuler(Instant.now());
    }
}
