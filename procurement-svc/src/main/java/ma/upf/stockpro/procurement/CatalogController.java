package ma.upf.stockpro.procurement;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/suppliers")
public class CatalogController {
    private final JdbcClient db;

    public CatalogController(JdbcClient db) {
        this.db = db;
    }

    record Supplier(long id, String code, String name, String email, String phone, String address,
                    boolean active, long version) {}
    record SupplierInput(@NotBlank @Size(max = 40) String code, @NotBlank @Size(max = 150) String name,
                         @Email @Size(max = 254) String email, @Size(max = 40) String phone,
                         @Size(max = 300) String address, @NotNull Boolean active, @PositiveOrZero Long version) {}

    record Offer(long id, long supplierId, String sku, String designation, Long articleId, String articleReference,
                 String clientName, @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal unitPrice,
                 String currency, int minQuantity, int leadDays, boolean active, long version) {}
    record OfferInput(@NotBlank @Size(max = 60) String sku, @NotBlank @Size(max = 180) String designation,
                      @Positive Long articleId, String articleReference, String clientName,
                      @NotNull @Positive @Digits(integer = 10, fraction = 4) BigDecimal unitPrice,
                      @NotNull @Pattern(regexp = "MAD|EUR|USD") String currency,
                      @NotNull @Positive Integer minQuantity, @NotNull @PositiveOrZero Integer leadDays,
                      @NotNull Boolean active, @PositiveOrZero Long version) {}

    record Page<T>(List<T> items, boolean more) {}

    private <T> Page<T> page(JdbcClient.StatementSpec query, Class<T> type, String q, boolean active, int page) {
        if (q.length() > 120 || page < 0) throw invalid();
        List<T> rows = query.param("q", q.strip()).param("active", active).param("offset", 10L * page)
                .query(type).list();
        return new Page<>(rows.stream().limit(10).toList(), rows.size() > 10);
    }

    @GetMapping
    Page<Supplier> suppliers(@RequestParam(defaultValue = "") String q,
                             @RequestParam(defaultValue = "true") boolean active,
                             @RequestParam(defaultValue = "0") int page) {
        return page(db.sql("""
                select * from supplier where active=:active
                  and strpos(lower(concat_ws(' ',code,name,email,phone)),lower(:q))>0
                order by name,id limit 11 offset :offset
                """), Supplier.class, q, active, page);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Supplier create(@Valid @RequestBody SupplierInput input) {
        return saveSupplier(null, input);
    }

    @PutMapping("/{id}")
    Supplier update(@PathVariable long id, @Valid @RequestBody SupplierInput input) {
        return saveSupplier(id, input);
    }

    private Supplier saveSupplier(Long id, SupplierInput input) {
        if ((id == null) != (input.version == null)) throw invalid();
        var query = id == null ? db.sql("""
                insert into supplier(code,name,email,phone,address,active)
                values(:code,:name,:email,:phone,:address,:active) returning *
                """) : db.sql("""
                update supplier set code=:code,name=:name,email=:email,phone=:phone,address=:address,
                    active=:active,version=version+1 where id=:id and version=:version returning *
                """).param("id", id);
        return query.param("active", input.active).param("version", input.version)
                .param("email", input.email).param("phone", input.phone).param("address", input.address)
                .param("code", key(input.code, 40)).param("name", input.name.strip())
                .query(Supplier.class).optional().orElseThrow(this::stale);
    }

    @GetMapping("/{supplier}/offers")
    Page<Offer> offers(@PathVariable long supplier, @RequestParam(defaultValue = "") String q,
                       @RequestParam(defaultValue = "true") boolean active,
                       @RequestParam(defaultValue = "0") int page) {
        supplierActive(supplier, false);
        return page(db.sql("""
                select * from catalog_offer where supplier_id=:supplier and active=:active
                  and strpos(lower(concat_ws(' ',sku,designation,article_reference,client_name)),lower(:q))>0
                order by sku,id limit 11 offset :offset
                """).param("supplier", supplier), Offer.class, q, active, page);
    }

    @PostMapping("/{supplier}/offers")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Offer createOffer(@PathVariable long supplier, @Valid @RequestBody OfferInput input) {
        return saveOffer(supplier, null, input);
    }

    @PutMapping("/{supplier}/offers/{id}")
    @Transactional
    public Offer updateOffer(@PathVariable long supplier, @PathVariable long id, @Valid @RequestBody OfferInput input) {
        return saveOffer(supplier, id, input);
    }

    private Offer saveOffer(long supplier, Long id, OfferInput input) {
        if (!supplierActive(supplier, true))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Restore the supplier before editing its catalog.");
        if ((id == null) != (input.version == null)) throw invalid();
        if (input.articleId == null ? input.articleReference != null || input.clientName != null
                : input.articleReference == null || input.clientName == null) throw invalid();
        var query = id == null ? db.sql("""
                insert into catalog_offer(supplier_id,sku,designation,article_id,article_reference,client_name,
                    unit_price,currency,min_quantity,lead_days,active)
                values(:supplier,:sku,:designation,:articleId,:articleReference,:clientName,
                    :unitPrice,:currency,:minQuantity,:leadDays,:active) returning *
                """) : db.sql("""
                update catalog_offer set sku=:sku,designation=:designation,article_id=:articleId,
                    article_reference=:articleReference,client_name=:clientName,unit_price=:unitPrice,
                    currency=:currency,min_quantity=:minQuantity,lead_days=:leadDays,active=:active,version=version+1
                where supplier_id=:supplier and id=:id and version=:version returning *
                """).param("id", id);
        return query.param("active", input.active).param("version", input.version)
                .param("articleId", input.articleId).param("articleReference", input.articleReference)
                .param("clientName", input.clientName).param("unitPrice", input.unitPrice)
                .param("currency", input.currency).param("minQuantity", input.minQuantity)
                .param("leadDays", input.leadDays).param("supplier", supplier).param("sku", key(input.sku, 60))
                .param("designation", input.designation.strip()).query(Offer.class).optional().orElseThrow(this::stale);
    }

    private boolean supplierActive(long id, boolean lock) {
        return db.sql("select active from supplier where id=:id" + (lock ? " for share" : ""))
                .param("id", id).query(Boolean.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Supplier not found."));
    }

    private String key(String value, int max) {
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        if (normalized.isBlank() || normalized.length() > max) throw invalid();
        return normalized;
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Check the catalog fields and version.");
    }

    private ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Record missing or changed. Reload and try again.");
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> problem(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", e.getReason()));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String, String> duplicate() {
        return Map.of("message", "Supplier code or catalog SKU already used. Check archived entries too.");
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> badInput() {
        return Map.of("message", "Check the required fields, email, price, currency, quantity and lead time.");
    }
}
