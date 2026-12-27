package ma.upf.j2ee.backend.security;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Stateless
public class DashboardService {
    @EJB
    private AccessService access;

    @PersistenceContext(unitName = "stockpro")
    private EntityManager em;

    public record Overview(Long userId, String role, Map<String, Long> counts, List<String> assignments) {}
    public record HourlyPoint(Instant at, long current, long previous) {}
    public record Activity(List<HourlyPoint> orders, List<HourlyPoint> movements) {}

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

    @RolesAllowed({"ADMIN", "CHEF_ENTREPOT", "PREPARATEUR", "ACHETEUR", "TRANSITAIRE", "COMPTABLE", "CLIENT"})
    public Activity activity() {
        var identity = access.current();
        String role = identity.roles().stream().findFirst().orElseThrow(AccessDenied::new);
        String warehouseIds = identity.warehouseIds().stream().sorted().map(String::valueOf)
                .collect(Collectors.joining(","));
        String orderScope = switch (role) {
            case "ADMIN" -> "true";
            case "CLIENT" -> identity.clientId() == null ? "false" : "c.client_id = :clientId";
            case "CHEF_ENTREPOT", "PREPARATEUR" -> warehouseIds.isEmpty() ? "false"
                    : "c.entrepot_id in (" + warehouseIds + ")";
            default -> "false";
        };
        String movementScope = switch (role) {
            case "ADMIN" -> "true";
            case "CLIENT" -> identity.clientId() == null ? "false" : "a.client_id = :clientId";
            case "CHEF_ENTREPOT", "PREPARATEUR" -> warehouseIds.isEmpty() ? "false" : """
                    (m.source_id in (select e.id from emplacement e join allee al on al.id=e.allee_id
                        join zone z on z.id=al.zone_id where z.entrepot_id in (%s))
                    or m.destination_id in (select e.id from emplacement e join allee al on al.id=e.allee_id
                        join zone z on z.id=al.zone_id where z.entrepot_id in (%s)))
                    """.formatted(warehouseIds, warehouseIds);
            default -> "false";
        };
        Instant currentStart = Instant.now().truncatedTo(ChronoUnit.HOURS).minus(23, ChronoUnit.HOURS);
        Instant previousStart = currentStart.minus(24, ChronoUnit.HOURS);
        Instant end = currentStart.plus(24, ChronoUnit.HOURS);
        String ordersSql = """
                select floor(extract(epoch from c.cree_le)/3600)::bigint as bucket, count(*) as total
                from commande_sortie c
                where c.cree_le >= :from and c.cree_le < :until and %s
                group by bucket order by bucket
                """.formatted(orderScope);
        String movementsSql = """
                select floor(extract(epoch from m.valide_le)/3600)::bigint as bucket,
                    coalesce(sum(m.quantite),0)::bigint as total
                from mouvement_stock m join lot l on l.id=m.lot_id join article a on a.id=l.article_id
                where m.valide_le >= :from and m.valide_le < :until and %s
                group by bucket order by bucket
                """.formatted(movementScope);
        Long clientId = "CLIENT".equals(role) ? identity.clientId() : null;
        Map<Long, Long> orders = hourlyCounts(ordersSql, previousStart, end, clientId);
        Map<Long, Long> movements = hourlyCounts(movementsSql, previousStart, end, clientId);
        return new Activity(hourlyPoints(orders, currentStart), hourlyPoints(movements, currentStart));
    }

    private Map<Long, Long> hourlyCounts(String sql, Instant from, Instant until, Long clientId) {
        var query = em.createNativeQuery(sql).setParameter("from", Timestamp.from(from))
                .setParameter("until", Timestamp.from(until));
        if (clientId != null) query.setParameter("clientId", clientId);
        Map<Long, Long> counts = new HashMap<>();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        for (Object[] row : rows) counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        return counts;
    }

    private List<HourlyPoint> hourlyPoints(Map<Long, Long> counts, Instant currentStart) {
        return java.util.stream.IntStream.range(0, 24).mapToObj(index -> {
            Instant at = currentStart.plus(index, ChronoUnit.HOURS);
            long bucket = at.getEpochSecond() / 3600;
            return new HourlyPoint(at, counts.getOrDefault(bucket, 0L),
                    counts.getOrDefault(bucket - 24, 0L));
        }).toList();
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
