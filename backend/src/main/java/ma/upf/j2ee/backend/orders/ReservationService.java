package ma.upf.j2ee.backend.orders;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.inject.Inject;
import jakarta.persistence.*;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;

import java.time.*;
import java.util.List;

import static ma.upf.j2ee.backend.domain.CommandeSortie.Statut.*;

@Stateless
@RolesAllowed("CLIENT")
@TransactionAttribute(TransactionAttributeType.REQUIRED)
public class ReservationService {
    @PersistenceContext private EntityManager em;
    @EJB private AccessService access;
    @Inject private ReservationRelease releases;

    public void reserve(long id) {
        var order = owned(id);
        if (order.getStatut() != EN_ATTENTE_RESERVATION) throw changed();
        var lines = order.getLignes();
        var ids = lines.stream().map(l -> l.getArticle().getId()).sorted().toList();
        // Match receiving's lock order. FEFO priority is independent of row lock order.
        var articles = em.createQuery("""
                select a from Article a where a.id in :ids and a.client.id = :client order by a.id
                """, Article.class).setParameter("ids", ids).setParameter("client", order.getClient().getId())
                .setLockMode(LockModeType.PESSIMISTIC_READ).getResultList();
        if (articles.size() != ids.size()) throw new AccessDenied();
        List<Stock> candidates = em.createNativeQuery("""
                select s.* from stock s
                join lot l on l.id = s.lot_id
                join emplacement e on e.id = s.emplacement_id
                join allee a on a.id = e.allee_id
                join zone z on z.id = a.zone_id
                where l.article_id in (:ids) and z.entrepot_id = :warehouse
                  and s.quantite > s.reservee and not e.bloque
                order by s.id for update of s for share of e
                """, Stock.class).setParameter("ids", ids).setParameter("warehouse", order.getEntrepot().getId())
                .getResultList();
        var plan = FefoPlanner.plan(lines, candidates, LocalDate.now());
        for (var part : plan) em.persist(new Reservation(part.line(), part.stock(), part.units()));
        order.reserver(Instant.now());
    }

    public void validate(long id) {
        var order = owned(id);
        if (order.getStatut() != RESERVEE) throw changed();
        var today = LocalDate.now();
        var holds = em.createQuery("""
                select r from Reservation r where r.ligne.commande = :order
                """, Reservation.class).setParameter("order", order).getResultList();
        if (holds.isEmpty() || holds.stream().anyMatch(r -> !FefoPlanner.eligible(r.getStock(), today))) {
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
        if (order.getStatut() != RESERVEE) throw changed();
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
