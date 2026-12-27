package ma.upf.j2ee.backend.orders;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import ma.upf.j2ee.backend.catalog.Catalog.Option;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static ma.upf.j2ee.backend.orders.Orders.*;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed("CLIENT")
@TransactionAttribute(TransactionAttributeType.REQUIRED)
public class OrderService {
    @EJB private AccessService access;
    @PersistenceContext private EntityManager em;

    private AccessService.Identity owner() {
        var user = access.current();
        if (user.clientId() == null) throw new AccessDenied();
        return user;
    }

    public Context context() {
        var client = em.find(Client.class, owner().clientId());
        var warehouses = em.createQuery("select e from Entrepot e order by e.nom, e.id", Entrepot.class)
                .getResultStream().map(e -> new Option(e.getId(), e.getNom())).toList();
        return new Context(client.getRaisonSociale(), warehouses);
    }

    public Page<Product> products(String search, int page) {
        checkPage(page);
        if (search.length() > 200) throw new CatalogException(400, "Search text is too long.");
        var rows = em.createQuery("""
                select a from Article a where a.client.id = :owner and a.archiveLe is null
                and (locate(lower(:term), lower(a.reference)) > 0 or locate(lower(:term), lower(a.designation)) > 0)
                order by a.reference, a.id
                """, Article.class).setParameter("owner", owner().clientId()).setParameter("term", search.strip())
                .setFirstResult(page * 15).setMaxResults(16).getResultList();
        return new Page<>(rows.stream().limit(15)
                .map(a -> new Product(a.getId(), a.getReference(), a.getDesignation())).toList(), rows.size() > 15);
    }

    public Page<Summary> list(int page) {
        checkPage(page);
        var orders = em.createQuery("""
                select c from CommandeSortie c join fetch c.entrepot
                where c.client.id = :owner order by c.id desc
                """, CommandeSortie.class).setParameter("owner", owner().clientId())
                .setFirstResult(page * 10).setMaxResults(11).getResultList();
        return new Page<>(orders.stream().limit(10).map(this::summary).toList(), orders.size() > 10);
    }

    private void checkPage(int page) {
        if (page < 0 || page > 1_000_000) throw new CatalogException(400, "Invalid page.");
    }

    private Summary summary(CommandeSortie order) {
        var lines = order.getLignes().stream().map(l -> new Line(l.getArticle().getId(),
                l.getReference(), l.getDesignation(), l.getQuantite())).toList();
        return new Summary(order.getId(), order.getCreeLe(), order.getStatut(), order.getEntrepot().getNom(),
                lines, order.getAdresse(), order.getTransporteur(), order.getAttenteLe(), order.getExpiration(), allocations(order),
                packingAlerts(order), order.getStatut() == CommandeSortie.Statut.EXPEDIEE
                        ? Tracking.from(em.find(Expedition.class, order.getId())) : null);
    }

    private List<PackingAlert> packingAlerts(CommandeSortie order) {
        if (order.getStatut() != CommandeSortie.Statut.COLIS_BLOQUE
                && order.getStatut() != CommandeSortie.Statut.COLISEE
                && order.getStatut() != CommandeSortie.Statut.EXPEDIEE) return List.of();
        return em.createQuery("""
                select p.id, p.alertedAt from Colis p where p.commande=:order
                and p.alertedAt is not null order by p.id
                """, Object[].class).setParameter("order", order).getResultStream()
                .map(row -> new PackingAlert((Long) row[0], (java.time.Instant) row[1])).toList();
    }

    private List<Allocation> allocations(CommandeSortie order) {
        if (order.getStatut() != CommandeSortie.Statut.RESERVEE && order.getStatut() != CommandeSortie.Statut.VALIDEE) {
            return List.of();
        }
        return em.createQuery("""
                select l.reference, lot.numero, lot.dluo, sum(r.quantite)
                from Reservation r join r.ligne l join r.stock s join s.lot lot
                where l.commande = :order
                group by l.reference, lot.numero, lot.dluo, lot.id
                order by l.reference, lot.dluo, lot.id
                """, Object[].class).setParameter("order", order).getResultStream()
                .map(row -> new Allocation((String) row[0], (String) row[1], (java.time.LocalDate) row[2], (long) row[3]))
                .toList();
    }

    public Basket prepare(@Valid @NotNull Selection selection) {
        var user = owner();
        checkBilling(user.clientId());
        var warehouse = warehouse(selection.warehouseId());
        var ids = selection.items().stream().map(Item::articleId).toList();
        var articles = articles(user.clientId(), ids, false);
        var lines = selection.items().stream().map(item -> {
            var article = articles.get(item.articleId());
            return new Line(article.getId(), article.getReference(), article.getDesignation(), item.quantity());
        }).toList();
        return new Basket(UUID.randomUUID(), warehouse.getId(), warehouse.getNom(), lines);
    }

    private Entrepot warehouse(long id) {
        var warehouse = em.find(Entrepot.class, id);
        if (warehouse == null) throw new CatalogException(400, "Select an existing warehouse.");
        return warehouse;
    }

    private Map<Long, Article> articles(long clientId, List<Long> ids, boolean lock) {
        if (new HashSet<>(ids).size() != ids.size()) throw new CatalogException(400, "Duplicate article.");
        var query = em.createQuery("""
                select a from Article a where a.client.id = :owner and a.id in :ids order by a.id
                """, Article.class).setParameter("owner", clientId).setParameter("ids", ids);
        if (lock) query.setLockMode(LockModeType.PESSIMISTIC_READ);
        var found = query.getResultList();
        if (found.size() != ids.size()) throw new AccessDenied();
        if (found.stream().anyMatch(a -> a.getArchiveLe() != null)) {
            throw new CatalogException(409, "An article has been archived. Update the selection.");
        }
        return found.stream().collect(Collectors.toMap(Article::getId, Function.identity()));
    }

    private void checkBilling(long clientId) {
        var rows = em.createNativeQuery("select factures_impayees from solde_client where client_id = ?1 for share")
                .setParameter(1, clientId).getResultList();
        if (rows.isEmpty()) throw new CatalogException(409, "Billing status is unavailable. Contact support.");
        if (((Number) rows.get(0)).intValue() > 2) {
            throw new CatalogException(409, "Ordering is blocked while more than two invoices remain unpaid.");
        }
    }

    public Summary submit(Review review) {
        var user = owner();
        checkBilling(user.clientId());
        var basket = review.basket();
        var warehouse = warehouse(basket.warehouseId());
        var articles = articles(user.clientId(), basket.lines().stream().map(Line::articleId).toList(), true);
        var order = new CommandeSortie(basket.token(), em.getReference(Client.class, user.clientId()),
                warehouse, em.getReference(Utilisateur.class, user.id()), review.address(), review.carrier());
        for (var line : basket.lines()) {
            var article = articles.get(line.articleId());
            if (!line.reference().equals(article.getReference()) || !line.designation().equals(article.getDesignation())) {
                throw new CatalogException(409, "Article details changed. Review your selection again.");
            }
            order.ajouter(article, line.quantity());
        }
        em.persist(order);
        em.flush();
        return summary(order);
    }
}
