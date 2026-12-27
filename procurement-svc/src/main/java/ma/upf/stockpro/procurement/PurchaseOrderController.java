package ma.upf.stockpro.procurement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.MethodArgumentNotValidException;

@RestController
@RequestMapping("/api/v1/purchase-orders")
public class PurchaseOrderController {
    private final JdbcClient db;

    public PurchaseOrderController(JdbcClient db) {
        this.db = db;
    }

    record Order(long id, String orderNumber, long supplierId, String supplierCode, String supplierName,
                 String status, LocalDate placedAt, LocalDate expectedDeliveryAt, LocalDate deliveredAt,
                 String currency, BigDecimal totalAmount, Integer actualLeadDays, Integer delayDays) {}
    record Line(long id, long offerId, String sku, String designation, Long articleId, String articleReference,
                String clientName, int quantity, int receivedQuantity, BigDecimal unitPrice, String currency) {}
    record Delivery(long id, String reference, LocalDate receivedAt, List<DeliveryLine> lines) {}
    record DeliveryLine(long purchaseOrderLineId, String sku, int quantity) {}
    record Detail(Order order, List<Line> lines, List<Delivery> deliveries) {}
    record Page<T>(List<T> items, boolean more) {}
    record DailyPoint(LocalDate date, long current, long previous) {}
    record PurchaseActivity(List<DailyPoint> purchases) {}

    record LineInput(@Positive long offerId, @Positive int quantity) {}
    record CreateInput(@Positive long supplierId, @NotEmpty @Size(max = 50) List<@Valid LineInput> lines) {}
    record DeliveryLineInput(@Positive long purchaseOrderLineId, @Positive int quantity) {}
    record DeliveryInput(@NotBlank @Size(max = 80) String reference,
                         @NotEmpty @Size(max = 50) List<@Valid DeliveryLineInput> lines) {}

    @GetMapping
    Page<Order> list(@RequestParam(defaultValue = "") String q,
                     @RequestParam(defaultValue = "") String status,
                     @RequestParam(defaultValue = "0") int page) {
        if (q.length() > 120 || page < 0 || page > Integer.MAX_VALUE / 10) throw invalid();
        if (!status.isBlank() && !Set.of("ORDERED", "PARTIALLY_RECEIVED", "RECEIVED").contains(status)) throw invalid();
        var rows = db.sql("""
                select po.id,po.order_number as orderNumber,po.supplier_id as supplierId,
                    po.supplier_code as supplierCode,po.supplier_name as supplierName,po.status,
                    po.placed_at as placedAt,po.expected_delivery_at as expectedDeliveryAt,
                    po.delivered_at as deliveredAt,po.currency,po.total_amount as totalAmount,
                    case when po.delivered_at is null then null else po.delivered_at-po.placed_at end as actualLeadDays,
                    case when po.delivered_at is null then null else po.delivered_at-po.expected_delivery_at end as delayDays
                from purchase_order po
                where (:status='' or po.status=:status)
                  and strpos(lower(concat_ws(' ',po.order_number,po.supplier_code,po.supplier_name)),lower(:q))>0
                order by po.placed_at desc,po.id desc limit 11 offset :offset
                """).param("status", status).param("q", q.strip()).param("offset", 10L * page)
                .query(Order.class).list();
        return new Page<>(rows.stream().limit(10).toList(), rows.size() > 10);
    }

    @GetMapping("/activity")
    PurchaseActivity activity() {
        LocalDate today = db.sql("select current_date").query(LocalDate.class).single();
        LocalDate firstDay = today.minusDays(27);
        var rows = db.sql("""
                select placed_at as day,count(*) as total from purchase_order
                where placed_at between :first and :last group by placed_at order by placed_at
                """).param("first", firstDay).param("last", today).query(DayCount.class).list();
        Map<LocalDate, Long> counts = new HashMap<>();
        rows.forEach(row -> counts.put(row.day, row.total));
        var points = java.util.stream.IntStream.range(0, 14).mapToObj(index -> {
            LocalDate date = today.minusDays(13L - index);
            return new DailyPoint(date, counts.getOrDefault(date, 0L), counts.getOrDefault(date.minusDays(14), 0L));
        }).toList();
        return new PurchaseActivity(points);
    }

    @PostMapping
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    Detail create(@Valid @RequestBody CreateInput input) {
        if (new HashSet<>(input.lines.stream().map(LineInput::offerId).toList()).size() != input.lines.size())
            throw invalid();
        var supplier = db.sql("select id,code,name from supplier where id=:id and active=true for share")
                .param("id", input.supplierId).query(SupplierSnapshot.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Choose an active supplier."));
        var selected = new ArrayList<OfferSnapshot>();
        for (var line : input.lines) {
            var offer = db.sql("""
                    select id,supplier_id as supplierId,sku,designation,article_id as articleId,
                        article_reference as articleReference,client_name as clientName,unit_price as unitPrice,
                        currency,min_quantity as minQuantity,lead_days as leadDays
                    from catalog_offer where id=:id and supplier_id=:supplier and active=true for share
                    """).param("id", line.offerId).param("supplier", input.supplierId)
                    .query(OfferSnapshot.class).optional()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "An offer is unavailable. Reload the catalog."));
            if (line.quantity < offer.minQuantity) throw invalid();
            selected.add(offer);
        }
        String currency = selected.getFirst().currency;
        if (selected.stream().anyMatch(offer -> !offer.currency.equals(currency)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "All order lines must use the same currency.");
        int leadDays = selected.stream().mapToInt(OfferSnapshot::leadDays).max().orElse(0);
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < selected.size(); i++)
            total = total.add(selected.get(i).unitPrice.multiply(BigDecimal.valueOf(input.lines.get(i).quantity)));

        Long id = db.sql("""
                insert into purchase_order(supplier_id,supplier_code,supplier_name,status,placed_at,
                    expected_delivery_at,currency,total_amount)
                values(:supplier,:code,:name,'ORDERED',current_date,current_date+:leadDays,:currency,:total)
                returning id
                """).param("supplier", supplier.id).param("code", supplier.code).param("name", supplier.name)
                .param("leadDays", leadDays).param("currency", currency).param("total", total)
                .query(Long.class).single();
        db.sql("update purchase_order set order_number='PO-' || lpad(cast(id as text),6,'0') where id=:id")
                .param("id", id).update();
        for (int i = 0; i < selected.size(); i++) {
            var offer = selected.get(i);
            db.sql("""
                    insert into purchase_order_line(order_id,offer_id,sku,designation,article_id,
                        article_reference,client_name,quantity,unit_price,currency)
                    values(:order,:offer,:sku,:designation,:articleId,:articleReference,:clientName,
                        :quantity,:unitPrice,:currency)
                    """).param("order", id).param("offer", offer.id).param("sku", offer.sku)
                    .param("designation", offer.designation).param("articleId", offer.articleId)
                    .param("articleReference", offer.articleReference).param("clientName", offer.clientName)
                    .param("quantity", input.lines.get(i).quantity).param("unitPrice", offer.unitPrice)
                    .param("currency", offer.currency).update();
        }
        return detail(id);
    }

    @GetMapping("/{id}")
    Detail get(@PathVariable long id) {
        return detail(id);
    }

    @PostMapping("/{id}/deliveries")
    @Transactional
    Detail receive(@PathVariable long id, @Valid @RequestBody DeliveryInput input) {
        var order = db.sql("select status from purchase_order where id=:id for update").param("id", id)
                .query(String.class).optional().orElseThrow(this::missing);
        if (order.equals("RECEIVED")) throw new ResponseStatusException(HttpStatus.CONFLICT, "This purchase order is already complete.");
        if (new HashSet<>(input.lines.stream().map(DeliveryLineInput::purchaseOrderLineId).toList()).size() != input.lines.size())
            throw invalid();
        Long deliveryId = db.sql("insert into purchase_delivery(order_id,reference,received_at) values(:order,:reference,current_date) returning id")
                .param("order", id).param("reference", input.reference.strip()).query(Long.class).single();
        for (var line : input.lines) {
            var updated = db.sql("""
                    update purchase_order_line set received_quantity=received_quantity+:quantity
                    where id=:line and order_id=:order and received_quantity+:quantity<=quantity
                    returning id
                    """).param("quantity", line.quantity).param("line", line.purchaseOrderLineId).param("order", id)
                    .query(Long.class).optional();
            if (updated.isEmpty()) throw invalid();
            db.sql("insert into purchase_delivery_line(delivery_id,purchase_order_line_id,quantity) values(:delivery,:line,:quantity)")
                    .param("delivery", deliveryId).param("line", line.purchaseOrderLineId).param("quantity", line.quantity).update();
        }
        boolean complete = db.sql("select bool_and(received_quantity=quantity) from purchase_order_line where order_id=:id")
                .param("id", id).query(Boolean.class).single();
        db.sql("""
                update purchase_order set status=:status,delivered_at=case when :complete then current_date else null end
                where id=:id
                """).param("status", complete ? "RECEIVED" : "PARTIALLY_RECEIVED")
                .param("complete", complete).param("id", id).update();
        return detail(id);
    }

    private Detail detail(long id) {
        Order order = db.sql("""
                select po.id,po.order_number as orderNumber,po.supplier_id as supplierId,
                    po.supplier_code as supplierCode,po.supplier_name as supplierName,po.status,
                    po.placed_at as placedAt,po.expected_delivery_at as expectedDeliveryAt,
                    po.delivered_at as deliveredAt,po.currency,po.total_amount as totalAmount,
                    case when po.delivered_at is null then null else po.delivered_at-po.placed_at end as actualLeadDays,
                    case when po.delivered_at is null then null else po.delivered_at-po.expected_delivery_at end as delayDays
                from purchase_order po where po.id=:id
                """).param("id", id).query(Order.class).optional().orElseThrow(this::missing);
        var lines = db.sql("""
                select id,offer_id as offerId,sku,designation,article_id as articleId,
                    article_reference as articleReference,client_name as clientName,quantity,
                    received_quantity as receivedQuantity,unit_price as unitPrice,currency
                from purchase_order_line where order_id=:id order by id
                """).param("id", id).query(Line.class).list();
        var deliveries = db.sql("select id,reference,received_at as receivedAt from purchase_delivery where order_id=:id order by received_at,id")
                .param("id", id).query(DeliveryHead.class).list().stream().map(delivery -> new Delivery(delivery.id,
                    delivery.reference, delivery.receivedAt, db.sql("""
                            select dl.purchase_order_line_id as purchaseOrderLineId,pol.sku,dl.quantity
                            from purchase_delivery_line dl join purchase_order_line pol on pol.id=dl.purchase_order_line_id
                            where dl.delivery_id=:delivery order by pol.id
                            """).param("delivery", delivery.id).query(DeliveryLine.class).list())).toList();
        return new Detail(order, lines, deliveries);
    }

    record SupplierSnapshot(long id, String code, String name) {}
    record OfferSnapshot(long id, long supplierId, String sku, String designation, Long articleId,
                         String articleReference, String clientName, BigDecimal unitPrice, String currency,
                         int minQuantity, int leadDays) {}
    record DeliveryHead(long id, String reference, LocalDate receivedAt) {}
    record DayCount(LocalDate day, long total) {}

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Check the supplier offers and quantities.");
    }
    private ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase order not found.");
    }
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> problem(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<?> duplicate() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", "That delivery reference is already recorded for this order."));
    }
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ResponseEntity<?> badInput() {
        return ResponseEntity.badRequest().body(Map.of("message", "Check the order or delivery quantities and required fields."));
    }
}
