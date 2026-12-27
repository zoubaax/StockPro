package ma.upf.j2ee.backend.catalog;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;
import java.util.*;

import static ma.upf.j2ee.backend.catalog.Catalog.*;
import static ma.upf.j2ee.backend.catalog.CatalogException.*;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"ADMIN", "CHEF_ENTREPOT"})
public class WarehouseService {
    @PersistenceContext
    private EntityManager em;
    @EJB
    private AccessService access;

    public List<Site> sites() {
        var caller = access.current();
        boolean admin = caller.roles().contains("ADMIN");
        if (!admin && caller.warehouseIds().isEmpty()) return List.of();
        var query = em.createQuery(admin ? "select e from Entrepot e order by e.code" :
                "select e from Entrepot e where e.id in :ids order by e.code", Entrepot.class);
        if (!admin) query.setParameter("ids", caller.warehouseIds());
        return query.getResultList().stream().map(e -> new Site(e.getId(), e.getCode(), e.getNom(),
                e.getZones().stream().map(z -> new ZoneRow(z.getId(), z.getCode(),
                        z.getAllees().stream().map(a -> new Option(a.getId(), a.getCode())).toList())).toList())).toList();
    }

    public Page<Location> locations(long warehouse, int page) {
        require(page >= 0 && page <= 1_000_000, "Invalid page.");
        checkScope(warehouse);
        var layout = em.createEntityGraph(Emplacement.class);
        layout.addSubgraph("allee").addAttributeNodes("zone");
        var rows = em.createQuery("""
                select e from Emplacement e join e.allee a join a.zone z
                where z.entrepot.id=:id order by z.code, a.code, e.code
                """, Emplacement.class).setParameter("id", warehouse)
                .setHint("jakarta.persistence.fetchgraph", layout)
                .setFirstResult(page * 25).setMaxResults(26).getResultList();
        return new Page<>(rows.stream().limit(25).map(e -> new Location(e.getId(), e.getAllee().getZone().getCode(),
                e.getAllee().getCode(), e.getCode(), e.getTypeEmplacement(), e.getCapaciteMm3(),
                e.getCapaciteG(), e.isBloque(), e.getVersion())).toList(), rows.size() > 25);
    }

    @RolesAllowed("ADMIN")
    public long createWarehouse(@Valid @NotNull SiteInput input) {
        access.requireAdmin();
        require(input.name() != null && !input.name().isBlank(), "Warehouse name required.");
        return save(new Entrepot(input.code().strip(), input.name().strip()));
    }

    public long createZone(long warehouse, @Valid @NotNull SiteInput input) {
        checkScope(warehouse);
        return save(new Zone(find(Entrepot.class, warehouse), input.code().strip()));
    }

    public long createAisle(long zoneId, @Valid @NotNull SiteInput input) {
        var zone = find(Zone.class, zoneId);
        checkScope(zone.getEntrepot().getId());
        return save(new Allee(zone, input.code().strip()));
    }

    public long createLocation(long aisleId, @Valid @NotNull SiteInput input) {
        var aisle = find(Allee.class, aisleId);
        checkScope(aisle.getZone().getEntrepot().getId());
        validateCapacity(input);
        return save(new Emplacement(aisle, input.code().strip(), input.type(), input.volumeMm3(), input.weightG()));
    }

    public void configure(long id, @Valid @NotNull SiteInput input) {
        var location = find(Emplacement.class, id);
        checkScope(location.getAllee().getZone().getEntrepot().getId());
        em.lock(location, LockModeType.PESSIMISTIC_WRITE);
        checkVersion(location.getVersion(), input.version());
        require(location.getCode().equals(input.code()), "Location codes cannot be changed.");
        validateCapacity(input);
        boolean occupied = !em.createQuery("select s.id from Stock s where s.emplacement.id=:id and s.quantite>0",
                Long.class).setParameter("id", id).setMaxResults(1).getResultList().isEmpty();
        if (occupied && (input.type() != location.getTypeEmplacement() || input.weightG() < location.getCapaciteG()
                || input.volumeMm3() < location.getCapaciteMm3())) {
            throw new CatalogException(409, "Only capacity increases are allowed on occupied locations.");
        }
        location.configurer(input.type(), input.volumeMm3(), input.weightG());
    }

    private void validateCapacity(SiteInput input) {
        require(input.type() != null && input.volumeMm3() > 0 && input.weightG() > 0,
                "Choose a type and positive capacities.");
    }

    private void checkScope(long id) {
        if (!access.current().roles().contains("ADMIN")) access.requireWarehouse(id);
    }

    private <T> T find(Class<T> type, long id) {
        var entity = em.find(type, id);
        if (entity == null) throw new AccessDenied();
        return entity;
    }

    private long save(Entite entity) {
        try {
            em.persist(entity);
            em.flush();
            return entity.getId();
        } catch (PersistenceException error) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof java.sql.SQLException sql && "23505".equals(sql.getSQLState())) {
                    throw new CatalogException(409, "Code already used at this level.");
                }
            }
            throw error;
        }
    }
}
