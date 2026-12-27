package ma.upf.j2ee.backend.packing;

import jakarta.annotation.Resource;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.inject.Inject;
import jakarta.jms.JMSContext;
import jakarta.persistence.*;
import jakarta.validation.*;
import jakarta.validation.constraints.*;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;
import java.time.Instant;
import java.util.*;
import static ma.upf.j2ee.backend.domain.CommandeSortie.Statut.*;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"CHEF_ENTREPOT", "PREPARATEUR"})
public class PackingService {
    @PersistenceContext private EntityManager em;
    @EJB private AccessService access;
    @Inject private Validator validator;
    @Inject private JMSContext jms;
    @Resource(lookup = "java:app/jms/PackingRelease") private jakarta.jms.Queue alerts;

    public record Item(@Positive long lineId, @Positive int quantity) {}
    public record Box(@Positive long measured, @NotEmpty @Size(max=50) List<@NotNull @Valid Item> items) {}
    public record Inspection(@NotEmpty @Size(max=100) List<@NotNull @Valid Box> boxes) {}
    public record Release(@NotBlank @Size(max=500) String justification) {}
    public record Line(long id, String reference, String designation, int quantity, long grams, String hazard) {}
    public record Parcel(long id, long expected, long measured, List<Colis.Content> contents,
                         String reason, boolean blocked, Instant releasedAt, String justification) {}
    public record Job(long id, String warehouse, CommandeSortie.Statut state, List<Line> lines, List<Parcel> parcels) {}

    public Page<Job> list(String state, int page) {
        if (page < 0 || page > 1_000_000 || !Set.of("PREPAREE", "COLIS_BLOQUE", "COLISEE").contains(state)) {
            throw new CatalogException(400, "Invalid packing filter.");
        }
        var user = access.current();
        boolean manager = user.roles().contains("CHEF_ENTREPOT");
        if (user.warehouseIds().isEmpty()) return new Page<>(List.of(), false);
        var states = state.equals("COLISEE") ? List.of(COLISEE, EXPEDIEE) : List.of(CommandeSortie.Statut.valueOf(state));
        var query = em.createQuery("""
                select c from CommandeSortie c where c.statut in :states and c.entrepot.id in :sites
                """ + (manager ? "" : " and c.vague.preparateur.id=:picker") + " order by c.id desc",
                CommandeSortie.class).setParameter("states", states)
                .setParameter("sites", user.warehouseIds());
        if (!manager) query.setParameter("picker", user.id());
        var rows = query.setFirstResult(page * 10).setMaxResults(11).getResultList();
        return new Page<>(rows.stream().limit(10).map(o -> view(o, manager)).toList(), rows.size() > 10);
    }

    private List<Colis> parcels(CommandeSortie order) {
        return em.createQuery("select p from Colis p where p.commande=:order order by p.id", Colis.class)
                .setParameter("order", order).getResultList();
    }

    private Job view(CommandeSortie order, boolean manager) {
        var lines = order.getLignes().stream().map(l -> new Line(l.getId(), l.getReference(), l.getDesignation(),
                l.getQuantite(), l.getArticle().getPoidsG(), l.getArticle().getClasseDanger())).toList();
        var boxes = parcels(order).stream().map(p -> new Parcel(p.getId(), p.expected(), p.measured(),
                p.contents(), p.reason(), p.blocked(), p.releasedAt(), manager ? p.justification() : null)).toList();
        return new Job(order.getId(), order.getEntrepot().getNom(), order.getStatut(), lines, boxes);
    }

    private CommandeSortie lock(long id, AccessService.Identity user) {
        var order = em.find(CommandeSortie.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (order == null || order.getVague() == null || !user.warehouseIds().contains(order.getEntrepot().getId())) {
            throw new AccessDenied();
        }
        return order;
    }

    @RolesAllowed("PREPARATEUR")
    public Job check(long id, @NotNull @Valid Inspection input) {
        var user = access.current();
        var order = lock(id, user);
        if (!order.getVague().getPreparateur().getId().equals(user.id())) throw new AccessDenied();
        if (order.getStatut() != PREPAREE) throw new CatalogException(409, "Order is not awaiting packing.");
        var remaining = new HashMap<Long, Integer>();
        var lines = new HashMap<Long, LigneCommande>();
        for (var line : order.getLignes()) {
            remaining.put(line.getId(), line.getQuantite());
            lines.put(line.getId(), line);
        }
        var rules = new HashMap<Classes, Boolean>();
        List<Object[]> pairs = em.createNativeQuery("select classe_a, classe_b, compatible from compatibilite_danger")
                .getResultList();
        for (var row : pairs) rules.put(new Classes((String) row[0], (String) row[1]), (Boolean) row[2]);
        var parcels = new ArrayList<Colis>();
        for (var box : input.boxes()) {
            var items = new ArrayList<Colis.Content>();
            var seen = new HashSet<Long>();
            long expected = 0;
            for (var item : box.items()) {
                if (!seen.add(item.lineId()) || remaining.getOrDefault(item.lineId(), 0) < item.quantity()) {
                    throw new CatalogException(400, "Check quantities and duplicate or unknown order lines.");
                }
                remaining.merge(item.lineId(), -item.quantity(), Integer::sum);
                var article = lines.get(item.lineId()).getArticle();
                var grams = article.getPoidsG();
                try {
                    expected = Math.addExact(expected, Math.multiplyExact(grams, item.quantity()));
                } catch (ArithmeticException tooHeavy) {
                    throw new CatalogException(400, "Parcel weight exceeds the supported range.");
                }
                items.add(new Colis.Content(item.lineId(), item.quantity(), grams, article.getClasseDanger()));
            }
            var reasons = new ArrayList<String>();
            var weight = new WithinTolerance.Weight(expected, box.measured());
            validator.validate(weight).forEach(issue -> reasons.add(issue.getMessage()));
            String hazard = hazardIssue(items, rules);
            if (hazard != null) reasons.add(hazard);
            parcels.add(new Colis(order, items, expected, box.measured(), user.id(),
                    reasons.isEmpty() ? null : String.join(" ", reasons)));
        }
        if (remaining.values().stream().anyMatch(n -> n != 0)) {
            throw new CatalogException(400, "Pack the exact quantity of each order line across all parcels.");
        }
        parcels.forEach(em::persist);
        order.controlerColis(parcels.stream().anyMatch(Colis::blocked));
        return view(order, false);
    }

    record Classes(String a, String b) {
        Classes {
            if (a.compareTo(b) > 0) {
                String swap = a;
                a = b;
                b = swap;
            }
        }
    }

    static String hazardIssue(List<Colis.Content> items, Map<Classes, Boolean> rules) {
        var classes = items.stream().map(Colis.Content::hazard).filter(h -> h != null && !h.isBlank())
                .map(h -> h.strip().toUpperCase(Locale.ROOT)).toList();
        for (int i = 0; i < classes.size(); i++) {
            for (int j = i + 1; j < classes.size(); j++) {
                var pair = new Classes(classes.get(i), classes.get(j));
                Boolean compatible = rules.get(pair);
                if (compatible == null && pair.a().equals(pair.b())) continue;
                if (!Boolean.TRUE.equals(compatible)) {
                    return (compatible == null ? "Unverified" : "Incompatible") + " danger classes: "
                            + pair.a() + " / " + pair.b() + ".";
                }
            }
        }
        return null;
    }

    @RolesAllowed("CHEF_ENTREPOT")
    public Job release(long id, long parcel, @NotNull @Valid Release reason) {
        var user = access.current();
        var order = lock(id, user);
        if (order.getStatut() != COLIS_BLOQUE) throw new CatalogException(409, "Order is not blocked.");
        var boxes = parcels(order);
        var box = boxes.stream().filter(p -> p.getId() == parcel).findFirst().orElseThrow(AccessDenied::new);
        if (!box.blocked()) throw new CatalogException(409, "Parcel is not blocked.");
        if (reason.justification().isBlank()) throw new CatalogException(400, "A justification is required.");
        box.release(user.id(), reason.justification());
        order.controlerColis(boxes.stream().anyMatch(Colis::blocked));
        jms.createProducer().setProperty("parcelId", parcel).send(alerts, "packing-release");
        return view(order, true);
    }
}
