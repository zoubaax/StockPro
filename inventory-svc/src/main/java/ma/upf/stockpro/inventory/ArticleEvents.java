package ma.upf.stockpro.inventory;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api/v1/inventory/articles")
class ArticleEvents {
    private final JdbcClient db;

    ArticleEvents(JdbcClient db) {
        this.db = db;
    }

    record Entry(String kind, long time, long warehouse, Long location, Integer quantity,
                 Integer expected, String type, String status) {}

    @GetMapping("/{article}/history")
    List<Entry> history(@PathVariable long article, @RequestParam(required=false) List<Long> warehouseIds,
                        @RequestParam(defaultValue="0") int offset) {
        if (article <= 0 || offset < 0 || offset > 25_000_000)
            throw new ResponseStatusException(BAD_REQUEST);
        if (warehouseIds != null && warehouseIds.isEmpty()) return List.of();
        String scope = warehouseIds == null ? "" : " and warehouse_id in (:warehouses)";
        var query = db.sql("""
            select kind, floor(extract(epoch from observed_at)*1000)::bigint as time,
                   warehouse_id as warehouse, location_id as location, quantity, expected, type, status
            from (
                select 'COUNT' as kind, event_id, observed_at, warehouse_id, location_id,
                       counted_quantity as quantity, expected_quantity as expected, null as type, null as status
                from cycle_count where article_id=:article
                union all
                select 'ANOMALY', event_id, observed_at, warehouse_id, location_id,
                       null, null, anomaly_type, status
                from inventory_anomaly where article_id=:article
            ) events where true
            """ + scope + " order by observed_at desc, kind, event_id desc limit 100 offset :offset")
            .param("article", article).param("offset", offset);
        if (warehouseIds != null) query.param("warehouses", warehouseIds);
        return query.query(Entry.class).list();
    }
}
