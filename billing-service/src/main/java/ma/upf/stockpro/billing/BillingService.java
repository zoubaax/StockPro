package ma.upf.stockpro.billing;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import ma.upf.stockpro.billing.customs.CustomsDutyPort;
import ma.upf.stockpro.billing.customs.CustomsDutyResult;
import org.apache.cxf.jaxws.JaxWsProxyFactoryBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class BillingService {
    private final JdbcClient db;
    private final String customsUrl;
    private final CircuitBreaker customsCircuit = CircuitBreaker.of("douane", CircuitBreakerConfig.custom()
            .failureRateThreshold(50).slidingWindowSize(10).minimumNumberOfCalls(3)
            .waitDurationInOpenState(Duration.ofSeconds(30)).build());

    public BillingService(JdbcClient db, @Value("${stockpro.customs-url:http://127.0.0.1:8085/services/customs}") String customsUrl) {
        this.db = db; this.customsUrl = customsUrl;
    }

    public record Charge(long id, long clientId, String description, BigDecimal amount, String currency,
                         boolean active, String createdBy, Instant createdAt) {}
    public record Invoice(UUID id, long clientId, LocalDate periodStart, LocalDate periodEnd, Instant issuedAt,
                          LocalDate dueAt, String currency, BigDecimal totalAmount, BigDecimal paidAmount, String status) {}
    public record Line(long id, String description, BigDecimal amount, String currency) {}
    public record Payment(UUID id, UUID invoiceId, BigDecimal amount, String reference, String recordedBy, Instant paidAt) {}
    public record InvoiceDetail(Invoice invoice, List<Line> lines, List<Payment> payments) {}
    public record PaymentInput(UUID eventId, BigDecimal amount, String reference, String actorSub) {}
    public record CustomsCase(UUID id, long clientId, String nomenclatureCode, String originCountry,
            BigDecimal customsValueMad, BigDecimal dutyMad, BigDecimal vatMad, BigDecimal serviceFeeMad,
            BigDecimal totalTaxesMad, String status, int attempts, String lastError, String createdBy,
            Instant createdAt, Instant updatedAt) {}

    public List<Charge> charges(Long clientId, boolean activeOnly) {
        String sql = "select id,client_id as clientId,description,amount,currency,active,created_by as createdBy,created_at as createdAt from recurring_charge where 1=1"
                + (clientId == null ? "" : " and client_id=:client") + (activeOnly ? " and active" : "") + " order by client_id,id";
        var query = db.sql(sql); if (clientId != null) query.param("client", clientId);
        return query.query(Charge.class).list();
    }

    public Charge addCharge(long clientId, String description, BigDecimal amount, String actor) {
        if (description == null || description.isBlank() || description.length() > 200 || amount == null || amount.signum() <= 0 || amount.scale() > 2)
            throw new ResponseStatusException(BAD_REQUEST, "Enter a description and a positive amount with at most two decimals.");
        return db.sql("""
                insert into recurring_charge(client_id,description,amount,created_by)
                values(:client,:description,:amount,:actor)
                returning id,client_id as clientId,description,amount,currency,active,created_by as createdBy,created_at as createdAt
                """).param("client", clientId).param("description", description.strip()).param("amount", amount)
                .param("actor", actor).query(Charge.class).single();
    }

    public void setChargeActive(long id, boolean active) {
        if (db.sql("update recurring_charge set active=:active where id=:id").param("active", active).param("id", id).update() != 1)
            throw new ResponseStatusException(NOT_FOUND, "Recurring charge not found.");
    }

    public List<Invoice> invoices(Long clientId, int page, int size) {
        if (page < 0 || page > 1_000_000 || size < 1 || size > 100) throw new ResponseStatusException(BAD_REQUEST, "Invalid invoice filter.");
        String sql = invoiceSelect() + (clientId == null ? "" : " where client_id=:client") + " order by period_start desc,client_id,id limit :limit offset :offset";
        var query = db.sql(sql); if (clientId != null) query.param("client", clientId);
        return query.param("limit", size).param("offset", (long) page * size).query(Invoice.class).list();
    }

    public InvoiceDetail invoice(UUID id) {
        Invoice invoice = findInvoice(id);
        List<Line> lines = db.sql("select id,description,amount,currency from invoice_line where invoice_id=:id order by id")
                .param("id", id).query(Line.class).list();
        List<Payment> payments = db.sql("select id,invoice_id as invoiceId,amount,reference,recorded_by as recordedBy,paid_at as paidAt from payment where invoice_id=:id order by paid_at,id")
                .param("id", id).query(Payment.class).list();
        return new InvoiceDetail(invoice, lines, payments);
    }

    @Transactional
    public Invoice recordPayment(UUID invoiceId, PaymentInput input) {
        if (input.eventId() == null || input.amount() == null || input.amount().signum() <= 0 || input.amount().scale() > 2
                || input.reference() == null || input.reference().isBlank() || input.reference().length() > 120
                || input.actorSub() == null || input.actorSub().isBlank())
            throw new ResponseStatusException(BAD_REQUEST, "Invalid payment details.");
        Payment existing = db.sql("select id,invoice_id as invoiceId,amount,reference,recorded_by as recordedBy,paid_at as paidAt from payment where id=:id")
                .param("id", input.eventId()).query(Payment.class).optional().orElse(null);
        if (existing != null) {
            if (!existing.invoiceId().equals(invoiceId)) throw new ResponseStatusException(CONFLICT, "Payment event ID is already used.");
            return findInvoice(invoiceId);
        }
        Invoice invoice = db.sql(invoiceSelect() + " where id=:id for update").param("id", invoiceId)
                .query(Invoice.class).optional().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Invoice not found."));
        BigDecimal remaining = invoice.totalAmount().subtract(invoice.paidAmount());
        if (input.amount().compareTo(remaining) > 0) throw new ResponseStatusException(CONFLICT, "Payment exceeds the remaining balance.");
        db.sql("insert into payment(id,invoice_id,amount,reference,recorded_by) values(:id,:invoice,:amount,:reference,:actor)")
                .param("id", input.eventId()).param("invoice", invoiceId).param("amount", input.amount())
                .param("reference", input.reference().strip()).param("actor", input.actorSub()).update();
        BigDecimal paid = invoice.paidAmount().add(input.amount());
        String status = paid.compareTo(invoice.totalAmount()) == 0 ? "PAID" : "PARTIALLY_PAID";
        return db.sql("update invoice set paid_amount=:paid,status=:status where id=:id returning " + invoiceColumns())
                .param("paid", paid).param("status", status).param("id", invoiceId).query(Invoice.class).single();
    }

    @Transactional
    public CustomsCase openCustomsCase(UUID id, long clientId, String code, String origin, BigDecimal value, String actor) {
        if (id == null || clientId <= 0 || code == null || !code.matches("[0-9]{6,10}") || origin == null
                || !origin.matches("[A-Za-z]{2}") || value == null || value.signum() <= 0 || value.scale() > 2)
            throw new ResponseStatusException(BAD_REQUEST, "Invalid customs case.");
        int inserted = db.sql("""
                insert into customs_case(id,client_id,nomenclature_code,origin_country,customs_value_mad,status,created_by)
                values(:id,:client,:code,:origin,:value,'EN_ATTENTE_DOUANE',:actor) on conflict(id) do nothing
                """).param("id", id).param("client", clientId).param("code", code).param("origin", origin.toUpperCase())
                .param("value", value).param("actor", actor).update();
        if (inserted == 1) quote(id, clientId, code, origin.toUpperCase(), value);
        return findCustomsCase(id);
    }

    public List<CustomsCase> customsCases(Long clientId, int page, int size) {
        if (page < 0 || page > 1_000_000 || size < 1 || size > 100) throw new ResponseStatusException(BAD_REQUEST, "Invalid customs filter.");
        String sql = customsSelect() + (clientId == null ? "" : " where client_id=:client") + " order by created_at desc,id limit :limit offset :offset";
        var query = db.sql(sql); if (clientId != null) query.param("client", clientId);
        return query.param("limit", size).param("offset", (long) page * size).query(CustomsCase.class).list();
    }

    public int unpaidCount(long clientId) {
        return db.sql("select count(*) from invoice where client_id=:client and status <> 'PAID'")
                .param("client", clientId).query(Integer.class).single();
    }

    @Scheduled(cron="${stockpro.billing.invoice-cron}", zone="UTC")
    @Transactional
    public void generatePreviousMonthInvoices() { generateInvoices(YearMonth.now(java.time.Clock.systemUTC()).minusMonths(1)); }

    @Transactional
    public int generateInvoices(YearMonth month) {
        LocalDate start = month.atDay(1), end = month.atEndOfMonth();
        List<Charge> active = db.sql("select id,client_id as clientId,description,amount,currency,active,created_by as createdBy,created_at as createdAt from recurring_charge where active and created_at < :next order by client_id,id")
                .param("next", java.sql.Timestamp.from(month.plusMonths(1).atDay(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()))
                .query(Charge.class).list();
        var grouped = active.stream().collect(java.util.stream.Collectors.groupingBy(Charge::clientId));
        List<CustomsCase> customs = db.sql(customsSelect() + " where status='CALCULEE' and created_at >= :start and created_at < :next")
                .param("start", java.sql.Timestamp.from(start.atStartOfDay(java.time.ZoneOffset.UTC).toInstant()))
                .param("next", java.sql.Timestamp.from(month.plusMonths(1).atDay(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()))
                .query(CustomsCase.class).list();
        var customsByClient = customs.stream().collect(java.util.stream.Collectors.groupingBy(CustomsCase::clientId));
        var clients = new java.util.HashSet<Long>(); clients.addAll(grouped.keySet()); clients.addAll(customsByClient.keySet());
        int generated = 0;
        for (Long clientId : clients) {
            List<Charge> lines = grouped.getOrDefault(clientId, List.of());
            List<CustomsCase> customsLines = customsByClient.getOrDefault(clientId, List.of());
            BigDecimal total = lines.stream().map(Charge::amount).reduce(BigDecimal.ZERO, BigDecimal::add)
                    .add(customsLines.stream().map(CustomsCase::totalTaxesMad).reduce(BigDecimal.ZERO, BigDecimal::add));
            UUID id = UUID.randomUUID();
            int inserted = db.sql("""
                    insert into invoice(id,client_id,period_start,period_end,issued_at,due_at,currency,total_amount,status)
                    values(:id,:client,:start,:end,clock_timestamp(),:due,'MAD',:total,'ISSUED') on conflict(client_id,period_start) do nothing
                    """).param("id", id).param("client", clientId).param("start", start).param("end", end)
                    .param("due", end.plusDays(30)).param("total", total).update();
            if (inserted == 0) continue;
            for (Charge line : lines) db.sql("insert into invoice_line(invoice_id,description,amount) values(:invoice,:description,:amount)")
                    .param("invoice", id).param("description", line.description()).param("amount", line.amount()).update();
            for (CustomsCase item : customsLines) {
                db.sql("insert into invoice_line(invoice_id,description,amount) values(:invoice,:description,:amount)")
                        .param("invoice", id).param("description", "Customs duties case " + item.id())
                        .param("amount", item.totalTaxesMad()).update();
                db.sql("update customs_case set status='FACTUREE',invoiced_invoice_id=:invoice,updated_at=clock_timestamp() where id=:id and status='CALCULEE'")
                        .param("invoice", id).param("id", item.id()).update();
            }
            generated++;
        }
        return generated;
    }

    @Scheduled(fixedDelay=60000, initialDelay=15000)
    @Transactional
    public void retryPendingCustomsCases() {
        List<CustomsCase> pending = db.sql(customsSelect() + " where status='EN_ATTENTE_DOUANE' and attempts < 20 order by updated_at limit 20")
                .query(CustomsCase.class).list();
        for (CustomsCase item : pending) quote(item.id(), item.clientId(), item.nomenclatureCode(), item.originCountry(), item.customsValueMad());
    }

    @Scheduled(cron="0 5 0 * * *", zone="UTC")
    public void markOverdueInvoices() {
        db.sql("update invoice set status='OVERDUE' where status in ('ISSUED','PARTIALLY_PAID') and due_at < current_date").update();
    }

    private void quote(UUID id, long client, String code, String origin, BigDecimal value) {
        try {
            var factory = new JaxWsProxyFactoryBean(); factory.setServiceClass(CustomsDutyPort.class); factory.setAddress(customsUrl);
            CustomsDutyResult result = customsCircuit.executeSupplier(() -> ((CustomsDutyPort) factory.create()).calculateDuties(code, origin, value));
            int updated = db.sql("""
                    update customs_case set duty_mad=:duty,vat_mad=:vat,service_fee_mad=:fee,total_taxes_mad=:total,
                        status='CALCULEE',attempts=attempts+1,last_error=null,updated_at=clock_timestamp() where id=:id and status='EN_ATTENTE_DOUANE'
                    """).param("duty", result.getDutyMad()).param("vat", result.getVatMad()).param("fee", result.getServiceFeeMad())
                    .param("total", result.getTotalTaxesMad()).param("id", id).update();
            if (updated == 1) attachToExistingInvoice(id);
        } catch (RuntimeException failure) {
            String message = failure.getMessage() == null ? "Customs quote unavailable." : failure.getMessage();
            if (message.length() > 500) message = message.substring(0, 500);
            db.sql("update customs_case set attempts=attempts+1,last_error=:error,updated_at=clock_timestamp() where id=:id and status='EN_ATTENTE_DOUANE'")
                    .param("error", message).param("id", id).update();
        }
    }

    private void attachToExistingInvoice(UUID caseId) {
        CustomsCase item = findCustomsCase(caseId);
        YearMonth month = YearMonth.from(item.createdAt().atZone(java.time.ZoneOffset.UTC));
        record ExistingInvoice(UUID id, BigDecimal total, String status) {}
        ExistingInvoice invoice = db.sql("select id,total_amount as total,status from invoice where client_id=:client and period_start=:start for update")
                .param("client", item.clientId()).param("start", month.atDay(1)).query(ExistingInvoice.class).optional().orElse(null);
        if (invoice == null) return;
        db.sql("insert into invoice_line(invoice_id,description,amount) values(:invoice,:description,:amount)")
                .param("invoice", invoice.id()).param("description", "Customs duties case " + item.id())
                .param("amount", item.totalTaxesMad()).update();
        db.sql("update invoice set total_amount=total_amount+:amount,status=case when status='PAID' then 'PARTIALLY_PAID' else status end where id=:id")
                .param("amount", item.totalTaxesMad()).param("id", invoice.id()).update();
        db.sql("update customs_case set status='FACTUREE',invoiced_invoice_id=:invoice where id=:id")
                .param("invoice", invoice.id()).param("id", item.id()).update();
    }

    private Invoice findInvoice(UUID id) {
        return db.sql(invoiceSelect() + " where id=:id").param("id", id).query(Invoice.class).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Invoice not found."));
    }
    private CustomsCase findCustomsCase(UUID id) {
        return db.sql(customsSelect() + " where id=:id").param("id", id).query(CustomsCase.class).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Customs case not found."));
    }
    private String invoiceSelect() { return "select " + invoiceColumns() + " from invoice"; }
    private String invoiceColumns() { return "id,client_id as clientId,period_start as periodStart,period_end as periodEnd,issued_at as issuedAt,due_at as dueAt,currency,total_amount as totalAmount,paid_amount as paidAmount,status"; }
    private String customsSelect() { return "select id,client_id as clientId,nomenclature_code as nomenclatureCode,origin_country as originCountry,customs_value_mad as customsValueMad,duty_mad as dutyMad,vat_mad as vatMad,service_fee_mad as serviceFeeMad,total_taxes_mad as totalTaxesMad,status,attempts,last_error as lastError,created_by as createdBy,created_at as createdAt,updated_at as updatedAt from customs_case"; }
}
