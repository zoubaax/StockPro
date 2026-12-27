package ma.upf.j2ee.backend.orders;

import jakarta.annotation.Resource;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;

import java.time.*;
import java.util.*;
import static jakarta.persistence.LockModeType.PESSIMISTIC_WRITE;
import static ma.upf.j2ee.backend.domain.CommandeSortie.Statut.VALIDEE;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"CHEF_ENTREPOT", "PREPARATEUR"})
public class PickingService {
    @PersistenceContext private EntityManager em;
    @EJB private AccessService access;
    @Resource private SessionContext context;

    public record Assignment(@Positive long warehouse, @Positive long picker,
                             @NotEmpty @Size(max = 50) List<@NotNull @Positive Long> orders) {}
    public record Candidate(long id, String client, long units) {}
    public record Picker(long id, long active) {}
    public record Options(List<Picker> pickers, List<Candidate> orders) {}
    public record Pick(long id, long orderId, String reference, String designation, String lot,
                       String zone, String aisle, String location, int quantity, Instant pickedAt) {}
    public record Wave(long id, String warehouse, long picker, Instant created, Instant completed,
                       List<Pick> picks) {}

    @RolesAllowed("CHEF_ENTREPOT")
    public Options options(long warehouse) {
        access.requireWarehouse(warehouse);
        List<Object[]> rows = em.createNativeQuery("""
                select a.utilisateur_id, count(v.id) from affectation_entrepot a
                left join vague v on v.preparateur_id=a.utilisateur_id and v.terminee_le is null
                where a.entrepot_id=:site and a.preparation
                group by a.utilisateur_id order by a.utilisateur_id
                """).setParameter("site", warehouse).getResultList();
        var pickers = rows.stream().map(row -> new Picker((Long) row[0], (Long) row[1])).toList();
        var orders = em.createQuery("""
                select c.id, c.client.raisonSociale, sum(l.quantite) from CommandeSortie c join c.lignes l
                where c.entrepot.id=:site and c.statut=:ready
                group by c.id, c.client.raisonSociale order by c.id
                """, Object[].class).setParameter("site", warehouse).setParameter("ready", VALIDEE)
                .getResultStream().map(row -> new Candidate((Long) row[0], (String) row[1], (Long) row[2])).toList();
        return new Options(pickers, orders);
    }

    @RolesAllowed("CHEF_ENTREPOT")
    public long create(@NotNull @Valid Assignment input) {
        access.requireWarehouse(input.warehouse());
        if (new HashSet<>(input.orders()).size() != input.orders().size()) {
            throw new CatalogException(400, "Select each order only once.");
        }
        // The same picker may work across sites. Serialize the capacity check on that user.
        var picker = em.find(Utilisateur.class, input.picker(), PESSIMISTIC_WRITE);
        if (picker == null || !assigned(input.picker(), input.warehouse())) throw new AccessDenied();
        long active = em.createQuery("""
                select count(v) from Vague v where v.preparateur=:picker and v.termineeLe is null
                """, Long.class).setParameter("picker", picker).getSingleResult();
        if (active >= 2) throw new CatalogException(409, "This picker already has two active waves.");
        var orders = em.createQuery("""
                select c from CommandeSortie c where c.entrepot.id=:site and c.id in :ids order by c.id
                """, CommandeSortie.class).setParameter("site", input.warehouse()).setParameter("ids", input.orders())
                .setLockMode(PESSIMISTIC_WRITE).getResultList();
        if (orders.size() != input.orders().size()) throw new AccessDenied();
        if (orders.stream().anyMatch(o -> o.getStatut() != VALIDEE)) {
            throw new CatalogException(409, "An order is no longer available. Refresh the list.");
        }
        var wave = new Vague(orders.getFirst().getEntrepot(), picker);
        em.persist(wave);
        orders.forEach(o -> o.affecter(wave));
        return wave.getId();
    }

    private boolean assigned(long picker, long site) {
        return !em.createNativeQuery("""
                select 1 from affectation_entrepot where utilisateur_id=:picker
                and entrepot_id=:site and preparation for share
                """).setParameter("picker", picker).setParameter("site", site).getResultList().isEmpty();
    }

    public Page<Wave> list(boolean completed, int page) {
        if (page < 0 || page > 1_000_000) throw new CatalogException(400, "Invalid page.");
        var user = access.current();
        if (user.warehouseIds().isEmpty()) return new Page<>(List.of(), false);
        boolean manager = user.roles().contains("CHEF_ENTREPOT");
        var query = em.createQuery("select v from Vague v join fetch v.entrepot where v.entrepot.id in :sites"
                + (manager ? "" : " and v.preparateur.id=:picker")
                + (completed ? " and v.termineeLe is not null" : " and v.termineeLe is null")
                + " order by v.id desc", Vague.class);
        if (!manager) query.setParameter("picker", user.id());
        var rows = query.setParameter("sites", user.warehouseIds()).setFirstResult(page * 10)
                .setMaxResults(11).getResultList();
        return new Page<>(rows.stream().limit(10).map(this::view).toList(), rows.size() > 10);
    }

    private Wave view(Vague wave) {
        // One pass through each aisle, with adjacent picks at the same bin kept together.
        var rows = em.createQuery("""
                select r.id, l.commande.id, l.reference, l.designation, s.lot.numero,
                       z.code, a.code, e.code, r.quantite, m.valideLe
                from Reservation r join r.ligne l join r.stock s join s.emplacement e
                join e.allee a join a.zone z left join r.sortie m
                where l.commande.vague=:wave
                order by z.code, a.code, e.code, s.lot.id, l.commande.id, r.id
                """, Object[].class).setParameter("wave", wave).getResultList();
        var picks = rows.stream().map(r -> new Pick((Long) r[0], (Long) r[1], (String) r[2],
                (String) r[3], (String) r[4], (String) r[5], (String) r[6], (String) r[7],
                (Integer) r[8], (Instant) r[9])).toList();
        return new Wave(wave.getId(), wave.getEntrepot().getNom(), wave.getPreparateur().getId(),
                wave.getCreeLe(), wave.getTermineeLe(), picks);
    }

    @RolesAllowed("PREPARATEUR")
    public void pick(long id, long reservation) {
        var user = access.current();
        var wave = em.find(Vague.class, id, PESSIMISTIC_WRITE);
        if (wave == null || !wave.getPreparateur().getId().equals(user.id())
                || !assigned(user.id(), wave.getEntrepot().getId())) throw new AccessDenied();
        var hold = em.createQuery("""
                select r from Reservation r where r.id=:id and r.ligne.commande.vague=:wave
                """, Reservation.class).setParameter("id", reservation).setParameter("wave", wave)
                .getResultStream().findFirst().orElseThrow(AccessDenied::new);
        if (wave.getTermineeLe() != null || hold.isPicked()) {
            throw new CatalogException(409, "Already picked. Refresh the wave.");
        }
        var stock = em.find(Stock.class, hold.getStock().getId(), PESSIMISTIC_WRITE);
        if (!FefoPlanner.eligible(stock, LocalDate.now()) || stock.getReservee() < hold.getQuantite()
                || !stock.getEmplacement().getAllee().getZone().getEntrepot().getId().equals(wave.getEntrepot().getId())) {
            throw new CatalogException(409, "Reserved stock unavailable. Contact your warehouse manager.");
        }
        em.persist(hold.prelever(context.getCallerPrincipal().getName()));
        var order = hold.getLigne().getCommande();
        em.flush();
        if (em.createQuery("""
                select r.id from Reservation r where r.ligne.commande=:order and r.sortie is null
                """, Long.class).setParameter("order", order).setMaxResults(1).getResultList().isEmpty()) {
            order.preparer();
            if (em.createQuery("""
                    select c.id from CommandeSortie c where c.vague=:wave and c.statut=:active
                    """, Long.class).setParameter("wave", wave).setParameter("active",
                    CommandeSortie.Statut.EN_PREPARATION).setMaxResults(1).getResultList().isEmpty()) {
                wave.terminer();
            }
        }
    }
}
