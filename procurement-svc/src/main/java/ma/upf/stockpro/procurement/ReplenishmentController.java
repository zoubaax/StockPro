package ma.upf.stockpro.procurement;

import java.math.BigDecimal;
import java.util.List;
import jakarta.validation.constraints.Positive;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/v1/replenishment")
public class ReplenishmentController {
    private final JdbcClient db;

    public ReplenishmentController(JdbcClient db) { this.db = db; }

    record Offer(long articleId, long offerId, long supplierId, String supplierName, String sku,
                 String designation, BigDecimal unitPrice, String currency, int minQuantity, int leadDays) {}

    @GetMapping("/offers")
    List<Offer> offers(@RequestParam List<@Positive Long> articleIds) {
        if (articleIds.isEmpty() || articleIds.size() > 500 || articleIds.stream().anyMatch(id -> id == null || id <= 0))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide between 1 and 500 article IDs.");
        return db.sql("""
                select o.article_id as articleId,o.id as offerId,s.id as supplierId,s.name as supplierName,
                       o.sku,o.designation,o.unit_price as unitPrice,o.currency,o.min_quantity as minQuantity,
                       o.lead_days as leadDays
                from catalog_offer o join supplier s on s.id=o.supplier_id
                where o.active=true and s.active=true and o.article_id in (:articleIds)
                order by o.article_id,o.unit_price,o.lead_days,s.name,o.id
                """).param("articleIds", articleIds).query(Offer.class).list();
    }
}
