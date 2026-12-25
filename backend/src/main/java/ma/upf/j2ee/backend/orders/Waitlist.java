package ma.upf.j2ee.backend.orders;

import jakarta.enterprise.context.Dependent;
import jakarta.persistence.*;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.AccessDenied;
import java.time.*;
import java.util.*;

import static ma.upf.j2ee.backend.domain.CommandeSortie.Statut.EN_LISTE_ATTENTE;

@Dependent
class Waitlist {
    @PersistenceContext EntityManager em;

    // Serialize direct reservations and promotions even when no stock row exists yet.
    void lockClient(long client) {
        em.createNativeQuery("select id from client where id = :id for no key update")
                .setParameter("id", client).getSingleResult();
    }

    boolean hasPriorityOrder(CommandeSortie order) {
        var ids = order.getLignes().stream().map(l -> l.getArticle().getId()).toList();
        return !em.createQuery("""
                select l.id from LigneCommande l join l.commande c
                where c.client = :client and c.entrepot = :site and c.statut = :waiting
                  and l.article.id in :ids
                """, Long.class).setParameter("client", order.getClient()).setParameter("site", order.getEntrepot())
                .setParameter("waiting", EN_LISTE_ATTENTE).setParameter("ids", ids).setMaxResults(1)
                .getResultList().isEmpty();
    }

    void promote(long client, long site) {
        lockClient(client);
        var queue = em.createQuery("""
                select c from CommandeSortie c where c.client.id = :client and c.entrepot.id = :site
                and c.statut = :waiting order by c.attenteLe, c.id
                """, CommandeSortie.class).setParameter("client", client).setParameter("site", site)
                .setParameter("waiting", EN_LISTE_ATTENTE).setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        // A blocked basket retains priority only on the articles it requests.
        var blocked = new HashSet<Long>();
        for (var order : queue) {
            var ids = order.getLignes().stream().map(l -> l.getArticle().getId()).toList();
            if (Collections.disjoint(ids, blocked)) {
                var plan = plan(order);
                if (plan.isPresent()) {
                    allocate(order, plan.get());
                    continue;
                }
            }
            blocked.addAll(ids);
        }
    }

    void allocate(CommandeSortie order, List<FefoPlanner.Allocation> plan) {
        for (var part : plan) em.persist(new Reservation(part.line(), part.stock(), part.units()));
        order.reserver(Instant.now());
    }

    Optional<List<FefoPlanner.Allocation>> plan(CommandeSortie order) {
        var lines = order.getLignes();
        var ids = lines.stream().map(l -> l.getArticle().getId()).sorted().toList();
        // Match receiving's lock order. FEFO priority is independent of row lock order.
        var articles = em.createQuery("""
                select a from Article a where a.id in :ids and a.client.id = :client order by a.id
                """, Article.class).setParameter("ids", ids).setParameter("client", order.getClient().getId())
                .setLockMode(LockModeType.PESSIMISTIC_READ).getResultList();
        if (articles.size() != ids.size()) throw new AccessDenied();
        List<Long> locked = em.createNativeQuery("""
                select s.id from stock s
                join lot l on l.id = s.lot_id
                join emplacement e on e.id = s.emplacement_id
                join allee a on a.id = e.allee_id
                join zone z on z.id = a.zone_id
                where l.article_id in (:ids) and z.entrepot_id = :warehouse
                  and s.quantite > s.reservee and not e.bloque and e.type_emplacement <> 'SOUS_DOUANE'
                  and (l.dluo is null or l.dluo >= :today)
                order by s.id for update of s for share of e
                """, Long.class).setParameter("today", LocalDate.now())
                .setParameter("ids", ids).setParameter("warehouse", order.getEntrepot().getId())
                .getResultList();
        return FefoPlanner.plan(lines, loadStock(locked), LocalDate.now());
    }

    List<Stock> loadStock(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        var graph = em.createEntityGraph(Stock.class);
        graph.addAttributeNodes("emplacement");
        graph.addSubgraph("lot").addAttributeNodes("article");
        return em.createQuery("select s from Stock s where s.id in :ids", Stock.class)
                .setParameter("ids", ids).setHint("jakarta.persistence.fetchgraph", graph).getResultList();
    }
}
