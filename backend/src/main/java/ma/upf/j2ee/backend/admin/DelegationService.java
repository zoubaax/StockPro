package ma.upf.j2ee.backend.admin;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.AccessService;
import java.time.Instant;
import java.util.List;
import java.util.ArrayList;
import jakarta.json.JsonValue;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"ADMIN", "CHEF_ENTREPOT"})
public class DelegationService {
    @PersistenceContext(unitName="stockpro") private EntityManager em;
    @EJB private AccessService access;
    @EJB private KeycloakAdministration keycloak;

    public record Input(@Positive long warehouseId, @NotBlank @Size(max=255) String delegateSub,
                        @Min(1) @Max(30) int days) {}
    public record Row(long id, long warehouseId, String warehouse, String fromSub, String toSub,
                      String startsAt, String expiresAt, String revokedAt, boolean active) {}
    public record WarehouseChoice(long id, String code, String name) {}
    public record ManagerChoice(String id, String username, String firstName, String lastName) {}

    public List<WarehouseChoice> eligibleWarehouses() {
        var caller = access.current();
        var user = em.find(Utilisateur.class, caller.id());
        if (user == null) return List.of();
        return user.getEntrepots().stream().map(w -> new WarehouseChoice(w.getId(), w.getCode(), w.getNom()))
                .sorted(java.util.Comparator.comparing(WarehouseChoice::code)).toList();
    }

    public List<ManagerChoice> managers() {
        var rows = keycloak.users("", 0, 500);
        var result = new ArrayList<ManagerChoice>();
        var current = em.find(Utilisateur.class, access.current().id());
        String currentSub = current == null ? "" : current.getKeycloakSub();
        rows.stream().map(JsonValue::asJsonObject).forEach(user -> {
            String id = user.getString("id", "");
            if (!id.isBlank() && !id.equals(currentSub) && keycloak.hasRole(id, "CHEF_ENTREPOT"))
                result.add(new ManagerChoice(id, user.getString("username", ""), user.getString("firstName", ""),
                        user.getString("lastName", "")));
        });
        return List.copyOf(result);
    }

    public List<Row> list() {
        var caller = access.current();
        var query = em.createQuery(caller.roles().contains("ADMIN") ? """
                select d from DelegationEntrepot d join fetch d.entrepot join fetch d.delegant join fetch d.delegue
                order by d.commenceLe desc, d.id desc
                """ : """
                select d from DelegationEntrepot d join fetch d.entrepot join fetch d.delegant join fetch d.delegue
                where d.delegant.id=:user or d.delegue.id=:user order by d.commenceLe desc, d.id desc
                """, DelegationEntrepot.class);
        if (!caller.roles().contains("ADMIN")) query.setParameter("user", caller.id());
        return query.setMaxResults(200).getResultList().stream().map(this::row).toList();
    }

    @RolesAllowed("CHEF_ENTREPOT")
    public Row create(@Valid Input input) {
        var caller = access.current();
        var from = em.find(Utilisateur.class, caller.id());
        if (from == null || from.getEntrepots().stream().noneMatch(w -> w.getId().equals(input.warehouseId())))
            throw new CatalogException(403, "You can delegate only a warehouse assigned directly to you.");
        if (from.getKeycloakSub().equals(input.delegateSub())) throw new CatalogException(400, "Choose another manager.");
        var to = em.createQuery("select u from Utilisateur u where u.keycloakSub=:sub", Utilisateur.class)
                .setParameter("sub", input.delegateSub()).getResultStream().findFirst()
                .orElseThrow(() -> new CatalogException(400, "The selected colleague has no StockPro profile."));
        if (!keycloak.hasRole(to.getKeycloakSub(), "CHEF_ENTREPOT"))
            throw new CatalogException(400, "Delegation is available only to another warehouse manager.");
        var warehouse = em.find(Entrepot.class, input.warehouseId());
        if (warehouse == null) throw new CatalogException(404, "Warehouse not found.");
        Instant now = Instant.now();
        var delegation = new DelegationEntrepot(from, to, warehouse, now, now.plusSeconds(input.days() * 86400L));
        em.persist(delegation); em.flush();
        return row(delegation);
    }

    @RolesAllowed("CHEF_ENTREPOT")
    public Row revoke(long id) {
        var caller = access.current();
        var delegation = em.find(DelegationEntrepot.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (delegation == null) throw new CatalogException(404, "Delegation not found.");
        if (!delegation.getDelegant().getId().equals(caller.id()))
            throw new CatalogException(403, "Only the manager who created this delegation can revoke it.");
        try { delegation.revoquer(Instant.now()); }
        catch (IllegalStateException ex) { throw new CatalogException(409, "This delegation is no longer active."); }
        return row(delegation);
    }

    private Row row(DelegationEntrepot d) {
        Instant now = Instant.now();
        return new Row(d.getId(), d.getEntrepot().getId(), d.getEntrepot().getNom(), d.getDelegant().getKeycloakSub(),
                d.getDelegue().getKeycloakSub(), d.getCommenceLe().toString(), d.getExpireLe().toString(),
                d.getRevoqueLe() == null ? null : d.getRevoqueLe().toString(), d.active(now));
    }
}
