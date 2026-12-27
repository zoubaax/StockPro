package ma.upf.j2ee.backend.orders;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.inject.Inject;
import jakarta.persistence.*;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;

import java.time.*;
import java.util.List;

import static ma.upf.j2ee.backend.domain.CommandeSortie.Statut.*;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed("CLIENT")
@TransactionAttribute(TransactionAttributeType.REQUIRED)
public class ReservationService {
    @PersistenceContext private EntityManager em;
    @EJB private AccessService access;
    @Inject private Waitlist queue;
    @Inject private ReservationRelease releases;

    public boolean reserve(long id) {
        var order = pending(id);
        if (queue.hasPriorityOrder(order)) return false;
        var plan = queue.plan(order);
        plan.ifPresent(parts -> queue.allocate(order, parts));
        return plan.isPresent();
    }

    public void waitlist(long id) {
        var order = pending(id);
        if (!queue.hasPriorityOrder(order) && queue.plan(order).isPresent()) {
            throw new CatalogException(409, "Stock is available. Reserve this order instead.");
        }
        order.rejoindreListe(Instant.now());
    }

    private CommandeSortie pending(long id) {
        var client = access.current().clientId();
        if (client == null) throw new AccessDenied();
        queue.lockClient(client);
        var order = owned(id);
        if (order.getStatut() != EN_ATTENTE_RESERVATION) throw changed();
        return order;
    }

    public void validate(long id) {
        var order = owned(id);
        if (order.getStatut() != RESERVEE) throw changed();
        List<Long> locked = em.createNativeQuery("""
                select s.id from reservation r join ligne_commande lc on lc.id = r.ligne_id
                join stock s on s.id = r.stock_id join lot l on l.id = s.lot_id
                join emplacement e on e.id = s.emplacement_id
                where lc.commande_id = :order order by s.id for share of l, e
                """, Long.class).setParameter("order", id).getResultList();
        var today = LocalDate.now();
        if (locked.isEmpty() || queue.loadStock(locked).stream().anyMatch(s -> !FefoPlanner.eligible(s, today))) {
            throw new CatalogException(409, "Reserved stock is no longer eligible. Cancel and place a new order.");
        }
        var now = Instant.now();
        if (!now.isBefore(order.getExpiration())) {
            throw new CatalogException(409, "Reservation expired. The stock will be released automatically.");
        }
        order.valider(now);
    }

    public void cancel(long id) {
        var order = owned(id);
        if (order.getStatut() != RESERVEE && order.getStatut() != EN_LISTE_ATTENTE) throw changed();
        releases.release(order);
    }

    private CommandeSortie owned(long id) {
        var user = access.current();
        if (user.clientId() == null) throw new AccessDenied();
        return em.createQuery("select c from CommandeSortie c where c.id = :id and c.client.id = :client",
                CommandeSortie.class).setParameter("id", id).setParameter("client", user.clientId())
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultStream().findFirst().orElseThrow(AccessDenied::new);
    }

    private CatalogException changed() {
        return new CatalogException(409, "Order status changed. Refresh to see the current reservation.");
    }
}
