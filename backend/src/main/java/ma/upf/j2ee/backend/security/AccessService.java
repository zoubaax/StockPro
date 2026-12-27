package ma.upf.j2ee.backend.security;

import jakarta.annotation.Resource;
import jakarta.annotation.security.DeclareRoles;
import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import ma.upf.j2ee.backend.domain.Entrepot;
import ma.upf.j2ee.backend.domain.DelegationEntrepot;
import ma.upf.j2ee.backend.domain.Utilisateur;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Stateless
@DenyAll
@DeclareRoles({"ADMIN", "CHEF_ENTREPOT", "PREPARATEUR", "ACHETEUR", "TRANSITAIRE", "COMPTABLE", "CLIENT"})
public class AccessService {
    @Resource
    private SessionContext context;

    @PersistenceContext(unitName = "stockpro")
    private EntityManager em;

    public record Identity(Long id, List<String> roles, Long clientId, Set<Long> warehouseIds) {}

    @RolesAllowed({"ADMIN", "CHEF_ENTREPOT", "PREPARATEUR", "ACHETEUR", "TRANSITAIRE", "COMPTABLE", "CLIENT"})
    public Identity current() {
        var user = em.createQuery("select u from Utilisateur u where u.keycloakSub = :sub", Utilisateur.class)
                .setParameter("sub", context.getCallerPrincipal().getName())
                .getResultStream().findFirst().orElseThrow(AccessDenied::new);
        var roles = List.of("ADMIN", "CHEF_ENTREPOT", "PREPARATEUR", "ACHETEUR",
                "TRANSITAIRE", "COMPTABLE", "CLIENT").stream().filter(context::isCallerInRole).toList();
        var warehouseIds = new java.util.HashSet<>(user.getEntrepots().stream().map(Entrepot::getId).toList());
        warehouseIds.addAll(em.createQuery("""
                select d.entrepot.id from DelegationEntrepot d
                where d.delegue.id=:user and d.revoqueLe is null and d.commenceLe<=:now and d.expireLe>:now
                """, Long.class).setParameter("user", user.getId()).setParameter("now", java.time.Instant.now()).getResultList());
        return new Identity(user.getId(), roles, user.getClient() == null ? null : user.getClient().getId(),
                Set.copyOf(warehouseIds));
    }

    @RolesAllowed("CLIENT")
    public void requireClient(long id) {
        if (!Long.valueOf(id).equals(current().clientId())) {
            throw new AccessDenied();
        }
    }

    @RolesAllowed("CHEF_ENTREPOT")
    public void requireWarehouse(long id) {
        if (!current().warehouseIds().contains(id)) {
            throw new AccessDenied();
        }
    }

    @RolesAllowed("ADMIN")
    public void requireAdmin() {
        current();
    }
}
