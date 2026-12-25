package ma.upf.j2ee.backend.security;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.List;
import java.util.Map;

@Stateless
public class DashboardService {
    @EJB
    private AccessService access;

    @PersistenceContext(unitName = "stockpro")
    private EntityManager em;

    public record Overview(Long userId, String role, Map<String, Long> counts, List<String> assignments) {}

    @RolesAllowed({"ADMIN", "CHEF_ENTREPOT", "PREPARATEUR", "ACHETEUR", "TRANSITAIRE", "COMPTABLE", "CLIENT"})
    public Overview current() {
        var identity = access.current();
        // The role priority is defined by AccessService. Never accept a scope from the browser.
        String role = identity.roles().stream().findFirst().orElseThrow(AccessDenied::new);
        return switch (role) {
            case "ADMIN" -> new Overview(identity.id(), role, Map.of(
                    "users", count("select count(u) from Utilisateur u"),
                    "clients", count("select count(c) from Client c"),
                    "warehouses", count("select count(e) from Entrepot e")), List.of());
            case "CLIENT" -> clientOverview(identity);
            case "CHEF_ENTREPOT", "PREPARATEUR" -> warehouseOverview(identity);
            default -> new Overview(identity.id(), role, Map.of(), List.of());
        };
    }

    private Overview clientOverview(AccessService.Identity identity) {
        Long id = identity.clientId();
        if (id == null) {
            throw new AccessDenied();
        }
        String name = em.createQuery("select c.raisonSociale from Client c where c.id = :id", String.class)
                .setParameter("id", id).getSingleResult();
        long articles = em.createQuery("""
                select count(a) from Article a where a.client.id = :id and a.archiveLe is null
                """, Long.class).setParameter("id", id).getSingleResult();
        var totals = em.createQuery("""
                select coalesce(sum(s.quantite), 0), coalesce(sum(s.reservee), 0)
                from Stock s where s.lot.article.client.id = :id
                """, Object[].class).setParameter("id", id).getSingleResult();
        long orders = em.createQuery("select count(c) from CommandeSortie c where c.client.id = :id", Long.class)
                .setParameter("id", id).getSingleResult();
        return new Overview(identity.id(), "CLIENT", Map.of("articles", articles, "units", (Long) totals[0],
                "reserved", (Long) totals[1], "orders", orders), List.of(name));
    }

    private Overview warehouseOverview(AccessService.Identity identity) {
        var ids = identity.warehouseIds();
        String role = identity.roles().getFirst();
        if (ids.isEmpty()) {
            return new Overview(identity.id(), role, Map.of(), List.of());
        }
        var names = em.createQuery("select e.nom from Entrepot e where e.id in :ids order by e.nom", String.class)
                .setParameter("ids", ids).getResultList();
        if ("PREPARATEUR".equals(role)) {
            return new Overview(identity.id(), role, Map.of("assigned", (long) names.size()), names);
        }
        long zones = em.createQuery("select count(z) from Zone z where z.entrepot.id in :ids", Long.class)
                .setParameter("ids", ids).getSingleResult();
        long locations = em.createQuery("""
                select count(e) from Emplacement e where e.allee.zone.entrepot.id in :ids
                """, Long.class).setParameter("ids", ids).getSingleResult();
        return new Overview(identity.id(), role, Map.of("assigned", (long) names.size(), "zones", zones,
                "locations", locations), names);
    }

    private long count(String query) {
        return em.createQuery(query, Long.class).getSingleResult();
    }
}
