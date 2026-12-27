package ma.upf.j2ee.backend.catalog;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.inject.Inject;
import jakarta.persistence.*;
import ma.upf.j2ee.backend.security.*;
import java.time.*;
import java.util.*;
import static ma.upf.j2ee.backend.catalog.Catalog.*;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"ADMIN", "CLIENT", "CHEF_ENTREPOT"})
public class HistoryService {
    private static final int LIMIT = 25;
    @PersistenceContext
    private EntityManager em;
    @EJB
    private AccessService access;
    @Inject
    private ArticleScope scope;

    // Mask the remote end of inter-warehouse transfers for a manager.
    private static final String HISTORY = """
        select h.kind, extract(epoch from h.occurred_at), l.numero, h.quantite,
               case when :global or sa.utilisateur_id is not null then src.code end,
               case when :global or da.utilisateur_id is not null then dst.code end
          from article_history h join lot l on l.id=h.lot_id
          left join emplacement src on src.id=h.source_id
          left join allee a on a.id=src.allee_id left join zone z on z.id=a.zone_id
          left join affectation_entrepot sa on sa.entrepot_id=z.entrepot_id and sa.utilisateur_id=:uid
          left join emplacement dst on dst.id=h.destination_id
          left join allee b on b.id=dst.allee_id left join zone w on w.id=b.zone_id
          left join affectation_entrepot da on da.entrepot_id=w.entrepot_id and da.utilisateur_id=:uid
         where l.article_id=:article and (:global or sa.utilisateur_id is not null or da.utilisateur_id is not null)
         order by h.occurred_at desc, h.event_id desc
        """;

    public Page<Event> history(long id, int page) {
        CatalogException.require(page >= 0 && page <= 1_000_000, "Invalid page.");
        var caller = access.current();
        boolean global = caller.roles().contains("ADMIN") || !caller.roles().contains("CHEF_ENTREPOT");
        if (global) scope.owned(id);
        List<?> records = em.createNativeQuery(HISTORY).setParameter("global", global)
                .setParameter("uid", caller.id()).setParameter("article", id)
                .setFirstResult(page * LIMIT).setMaxResults(LIMIT + 1).getResultList();
        if (!global && records.isEmpty() && !hasAssignedStock(id, caller)) throw new AccessDenied();
        return new Page<>(records.stream().limit(LIMIT).map(r -> event((Object[]) r)).toList(), records.size() > LIMIT);
    }

    private boolean hasAssignedStock(long id, AccessService.Identity caller) {
        return !caller.warehouseIds().isEmpty() && !em.createQuery("""
                select s.id from Stock s where s.lot.article.id=:id
                and s.emplacement.allee.zone.entrepot.id in :warehouses
                """, Long.class).setParameter("id", id).setParameter("warehouses", caller.warehouseIds())
                .setMaxResults(1).getResultList().isEmpty();
    }

    private Event event(Object[] row) {
        var instant = Instant.ofEpochMilli(((java.math.BigDecimal) row[1]).movePointRight(3).longValue());
        return new Event((String) row[0], instant, (String) row[2], (Integer) row[3], (String) row[4], (String) row[5]);
    }
}
