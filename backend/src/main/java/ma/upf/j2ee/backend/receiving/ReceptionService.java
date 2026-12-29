package ma.upf.j2ee.backend.receiving;

import jakarta.annotation.Resource;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.inject.Inject;
import jakarta.persistence.*;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import ma.upf.j2ee.backend.catalog.Catalog;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.orders.StockAvailable;
import ma.upf.j2ee.backend.security.AccessDenied;
import ma.upf.j2ee.backend.security.AccessService;

import java.time.LocalDate;
import java.util.*;
import static ma.upf.j2ee.backend.receiving.Receiving.*;

@Stateless
@Interceptors(AuditInterceptor.class)
@TransactionAttribute(TransactionAttributeType.REQUIRED)
@RolesAllowed({"ADMIN", "CHEF_ENTREPOT", "PREPARATEUR"})
public class ReceptionService {
    @PersistenceContext
    private EntityManager em;
    @EJB
    private AccessService access;
    @Inject
    private ReceivingStock stock;
    @Inject
    private StockAvailable available;
    @Resource
    private SessionContext context;

    @RolesAllowed("ADMIN")
    public List<Long> operators(long warehouse) {
        access.requireAdmin();
        List<?> rows = em.createNativeQuery("""
                select utilisateur_id from affectation_entrepot
                where entrepot_id=:warehouse and reception order by utilisateur_id
                """).setParameter("warehouse", warehouse).getResultList();
        return rows.stream().map(n -> ((Number) n).longValue()).toList();
    }

    @RolesAllowed("ADMIN")
    public long announce(@NotNull @Valid Notice notice) {
        access.requireAdmin();
        var site = em.find(Entrepot.class, notice.warehouseId(), LockModeType.PESSIMISTIC_WRITE);
        var client = em.find(Client.class, notice.clientId());
        if (site == null || client == null) throw new CatalogException(400, "Unknown client or warehouse.");
        if (notice.operatorId() != null && !eligible(site.getId(), notice.operatorId())) {
            throw new AccessDenied();
        }
        String reference = notice.reference().strip();
        if (!em.createQuery("select r.id from Reception r where r.entrepot=:site and r.reference=:ref", Long.class)
                .setParameter("site", site).setParameter("ref", reference).getResultList().isEmpty()) {
            throw new CatalogException(409, "This arrival reference already exists at this warehouse.");
        }
        var operator = notice.operatorId() == null ? null : em.getReference(Utilisateur.class, notice.operatorId());
        var receipt = new Reception(reference, site, client, operator, notice.due(), actor());
        Set<Long> seen = new HashSet<>();
        for (var line : notice.lines()) {
            if (!seen.add(line.lotId())) throw new CatalogException(400, "Combine duplicate lots into one line.");
            var lot = em.find(Lot.class, line.lotId());
            if (lot == null || !lot.getArticle().getClient().getId().equals(client.getId())) {
                throw new CatalogException(400, "All lots must belong to the selected client.");
            }
            if (lot.getArticle().getArchiveLe() != null) throw new CatalogException(409, "Article is archived.");
            receipt.ajouter(lot, line.quantity(), line.storage());
        }
        em.persist(receipt);
        return receipt.getId();
    }

    private boolean eligible(long warehouse, long operator) {
        return !em.createNativeQuery("""
                select 1 from affectation_entrepot
                where entrepot_id=:warehouse and utilisateur_id=:operator and reception
                """).setParameter("warehouse", warehouse).setParameter("operator", operator).getResultList().isEmpty();
    }

    public Catalog.Page<Receipt> list(boolean completed, int page, LocalDate day) {
        if (page < 0 || page > 1_000_000) throw new CatalogException(400, "Invalid page.");
        var user = access.current();
        boolean admin = user.roles().contains("ADMIN");
        boolean manager = user.roles().contains("CHEF_ENTREPOT");
        if (!admin && user.warehouseIds().isEmpty()) return new Catalog.Page<>(List.of(), false);

        var cb = em.getCriteriaBuilder();
        var query = cb.createQuery(Reception.class);
        var r = query.from(Reception.class);
        var where = new ArrayList<Predicate>();
        where.add(completed ? r.get("controleLe").isNotNull() : r.get("controleLe").isNull());
        if (!admin) {
            where.add(r.get("entrepot").get("id").in(user.warehouseIds()));
            if (!manager) {
                List<?> eligible = em.createNativeQuery("""
                        select entrepot_id from affectation_entrepot where utilisateur_id=:uid and reception
                        """).setParameter("uid", user.id()).getResultList();
                if (eligible.isEmpty()) return new Catalog.Page<>(List.of(), false);
                where.add(r.get("entrepot").get("id").in(eligible));
                where.add(cb.equal(r.get("operateur").get("id"), user.id()));
            }
        }
        if (day != null) {
            where.add(cb.equal(r.get("arriveePrevue"), day));
            where.add(r.get("slot").get("start").isNotNull());
            query.orderBy(cb.asc(r.get("slot").get("start")), cb.asc(r.get("id")));
        } else {
            query.orderBy(cb.desc(r.get("id")));
        }
        query.select(r).where(where.toArray(Predicate[]::new));
        var rows = em.createQuery(query).setFirstResult(page * 15).setMaxResults(16).getResultList();
        return new Catalog.Page<>(rows.stream().limit(15).map(row -> view(row, admin || manager)).toList(), rows.size() > 15);
    }

    @RolesAllowed({"CHEF_ENTREPOT", "PREPARATEUR"})
    public Receipt inspection(long id) {
        return view(pending(id, LockModeType.NONE), context.isCallerInRole("CHEF_ENTREPOT"));
    }

    @RolesAllowed({"CHEF_ENTREPOT", "PREPARATEUR"})
    public List<Placement> suggest(long id, @NotNull @Valid Inspection input) {
        var receipt = pending(id, LockModeType.NONE);
        return stock.propose(receipt, demands(receipt, input));
    }

    @RolesAllowed({"CHEF_ENTREPOT", "PREPARATEUR"})
    public Receipt confirm(long id, @NotNull @Valid Inspection input) {
        var receipt = pending(id, LockModeType.PESSIMISTIC_WRITE);
        if (input.placements() == null) throw new CatalogException(400, "Review the putaway plan first.");
        stock.lockForPosting(receipt, input.placements());
        var verified = stock.propose(receipt, demands(receipt, input));
        if (!verified.equals(input.placements())) {
            throw new CatalogException(409, "The putaway plan changed. Review it again.");
        }
        var lines = receipt.getLignes();
        var byId = new HashMap<Long, LigneReception>();
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            var check = input.checks().get(i);
            line.controler(check.received(), check.rejected(), check.reason());
            byId.put(line.getId(), line);
        }
        for (var placement : verified) stock.post(byId.get(placement.lineId()), placement, actor());
        receipt.terminer(actor());
        if (!verified.isEmpty()) available.publish(receipt.getClient().getId(), receipt.getEntrepot().getId());
        em.flush();
        return view(receipt, context.isCallerInRole("CHEF_ENTREPOT"));
    }

    private Reception pending(long id, LockModeType lock) {
        var user = access.current();
        var receipt = em.find(Reception.class, id, lock);
        if (receipt == null) throw new AccessDenied();
        long warehouse = receipt.getEntrepot().getId();
        if (user.roles().contains("CHEF_ENTREPOT")) {
            access.requireWarehouse(warehouse);
        } else if (!user.warehouseIds().contains(warehouse) || receipt.getOperateur() == null
                || !receipt.getOperateur().getId().equals(user.id()) || !eligible(warehouse, user.id())) {
            throw new AccessDenied();
        }
        if (receipt.getControleLe() != null) throw new CatalogException(409, "Receipt already processed.");
        return receipt;
    }

    private List<PutawayPlanner.Demand> demands(Reception receipt, Inspection input) {
        var lines = receipt.getLignes();
        if (lines.size() != input.checks().size()) throw new CatalogException(400, "Check every lot.");
        var demands = new ArrayList<PutawayPlanner.Demand>();
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            var check = input.checks().get(i);
            if (check.lineId() != line.getId() || check.accepted() < 0) {
                throw new CatalogException(400, "Invalid line or rejected quantity.");
            }
            if ((check.received() != line.getAttendue() || check.rejected() > 0)
                    && (check.reason() == null || check.reason().isBlank())) {
                throw new CatalogException(400, "Explain every discrepancy or rejection.");
            }
            if (check.accepted() == 0) continue;
            var lot = line.getLot();
            var article = lot.getArticle();
            if (!article.getClient().getId().equals(receipt.getClient().getId())) throw new AccessDenied();
            if (article.getArchiveLe() != null || lot.getDluo() != null && lot.getDluo().isBefore(LocalDate.now())) {
                throw new CatalogException(409, "Expired or archived lots must be rejected.");
            }
            var d = article.getDimensions();
            try {
                long volume = Math.multiplyExact((long) d.getLongueurMm() * d.getLargeurMm(), d.getHauteurMm());
                demands.add(new PutawayPlanner.Demand(line.getId(), line.getStockage(), check.accepted(), volume,
                        article.getPoidsG()));
            } catch (ArithmeticException ex) {
                throw new CatalogException(409, "Article exceeds storage capacity.");
            }
        }
        return demands;
    }

    private Receipt view(Reception receipt, boolean showContact) {
        var slot = receipt.getSlot();
        var appointment = slot == null ? null : new Appointment(slot.dock(), slot.from().toString(),
                slot.to().toString(), slot.carrier(), showContact ? slot.email() : null,
                slot.start().minus(DockSlot.LEAD), slot.sent(), slot.start());
        var lines = receipt.getLignes().stream().map(l -> new Line(l.getId(), l.getLot().getArticle().getReference(),
                l.getLot().getNumero(), l.getLot().getDluo(), l.getStockage(), l.getAttendue(),
                l.getRecue(), l.getRefusee(), l.getMotif())).toList();
        var operator = receipt.getOperateur();
        return new Receipt(receipt.getId(), receipt.getReference(), receipt.getEntrepot().getNom(),
                receipt.getClient().getRaisonSociale(), operator == null ? null : operator.getId(),
                receipt.getArriveePrevue(), receipt.getControleLe(), receipt.getVersion(), appointment, lines,
                receipt.getControleLe() == null ? List.of() : movements(receipt));
    }

    private List<Placement> movements(Reception receipt) {
        var rows = em.createQuery("""
                select m.ligne.id, e.id, z.code, a.code, e.code, m.quantite from Entree m
                join m.destination e join e.allee a join a.zone z
                where m.ligne.reception=:receipt order by m.id
                """, Object[].class).setParameter("receipt", receipt).getResultList();
        return rows.stream().map(r -> new Placement((Long) r[0], (Long) r[1],
                r[2] + " / " + r[3] + " / " + r[4], (Integer) r[5])).toList();
    }

    private String actor() {
        return context.getCallerPrincipal().getName();
    }
}
