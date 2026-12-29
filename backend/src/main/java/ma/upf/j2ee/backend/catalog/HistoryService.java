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
    @Inject
    private ma.upf.j2ee.backend.notifications.NotificationClient http;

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
        var movements = em.createNativeQuery(HISTORY).setParameter("global", global)
                .setParameter("uid", caller.id()).setParameter("article", id);
        var inventory = new ArrayDeque<Event>();
        var stock = new ArrayDeque<Event>();
        var result = new ArrayList<Event>();
        int stockOffset = 0, inventoryOffset = 0;
        boolean moreStock = true, moreInventory = global || !caller.warehouseIds().isEmpty();
        String token = moreInventory ? inventoryToken() : null;
        for (int index = 0; result.size() <= LIMIT; index++) {
            if (stock.isEmpty() && moreStock) {
                var records = movements.setFirstResult(stockOffset).setMaxResults(100).getResultList();
                for (Object row : records) stock.add(event((Object[]) row));
                stockOffset += records.size();
                moreStock = records.size() == 100;
            }
            if (inventory.isEmpty() && moreInventory) {
                var batch = inventoryEvents(id, inventoryOffset, token, global ? Set.of() : caller.warehouseIds());
                inventory.addAll(batch);
                inventoryOffset += batch.size();
                moreInventory = batch.size() == 100;
            }
            if (stock.isEmpty() && inventory.isEmpty()) break;
            boolean takeStock = inventory.isEmpty() || !stock.isEmpty()
                    && !stock.peek().time().isBefore(inventory.peek().time());
            Event next = takeStock ? stock.remove() : inventory.remove();
            if (index >= page * LIMIT) result.add(next);
        }
        if (!global && stockOffset == 0 && inventoryOffset == 0 && !hasAssignedStock(id, caller))
            throw new AccessDenied();
        return new Page<>(result.stream().limit(LIMIT).toList(), result.size() > LIMIT);
    }

    private String inventoryToken() {
        try {
            return http.serviceToken();
        } catch (IllegalStateException failure) {
            throw new CatalogException(503, "Inventory history unavailable.");
        }
    }

    private List<Event> inventoryEvents(long id, int offset, String token, Set<Long> warehouses) {
        String base = System.getenv().getOrDefault("STOCKPRO_INVENTORY_URL", "http://127.0.0.1:8093");
        String url = base + "/api/v1/inventory/articles/" + id + "/history?offset=" + offset;
        for (long warehouse : warehouses) url += "&warehouseIds=" + warehouse;
        try {
            var response = http.send(url, "GET", token, null);
            if (response.statusCode() != 200) throw new IllegalStateException();
            try (var reader = jakarta.json.Json.createReader(new java.io.StringReader(response.body()))) {
                return reader.readArray().getValuesAs(jakarta.json.JsonObject.class).stream().map(row ->
                    new Event(row.getString("kind"), Instant.ofEpochMilli(row.getJsonNumber("time").longValue()),
                        null, row.isNull("quantity") ? null : row.getInt("quantity"), null, null,
                        row.getJsonNumber("warehouse").longValue(), row.isNull("location") ? null : row.getJsonNumber("location").longValue(),
                        row.isNull("expected") ? null : row.getInt("expected"), row.getString("type", null), row.getString("status", null))
                ).toList();
            }
        } catch (IllegalStateException | jakarta.json.JsonException failure) {
            throw new CatalogException(503, "Inventory history unavailable.");
        }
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
        return new Event((String) row[0], instant, (String) row[2], (Integer) row[3], (String) row[4], (String) row[5], null, null, null, null, null);
    }
}
