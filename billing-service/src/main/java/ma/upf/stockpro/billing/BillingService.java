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
    @Value("${stockpro.customs.monthly-limit}") private BigDecimal monthlyLimit;
    private final CircuitBreaker customsCircuit = CircuitBreaker.of("douane", CircuitBreakerConfig.custom()
            .failureRateThreshold(50).slidingWindowSize(10).minimumNumberOfCalls(3)
            .waitDurationInOpenState(Duration.ofSeconds(30)).build());

    BigDecimal revenue(Long clientId, Instant start, Instant end) {
        return db.sql("""
                select coalesce(sum(net),0) from (
                    select total_amount as net from invoice
                    where issued_at>=:start and issued_at<:end
                      and (cast(:client as bigint) is null or client_id=:client)
                    union all
                    select -c.amount from credit_note c join invoice i on i.id=c.invoice_id
                    where c.issued_at>=:start and c.issued_at<:end
                      and (cast(:client as bigint) is null or i.client_id=:client)
                ) ledger
                """)
                .param("client", clientId, java.sql.Types.BIGINT)
                .param("start", java.time.OffsetDateTime.ofInstant(start, java.time.ZoneOffset.UTC))
                .param("end", java.time.OffsetDateTime.ofInstant(end, java.time.ZoneOffset.UTC))
                .query(BigDecimal.class).single();
    }

    public BillingService(JdbcClient db, @Value("${stockpro.customs-url:http://127.0.0.1:8085/services/customs}") String customsUrl) {
        this.db = db; this.customsUrl = customsUrl;
    }

    public record Charge(long id, long clientId, String description, BigDecimal amount, String currency,
                         boolean active, String createdBy, Instant createdAt) {}
    public record Invoice(UUID id, long clientId, LocalDate periodStart, LocalDate periodEnd, Instant issuedAt,
                          LocalDate dueAt, String currency, BigDecimal totalAmount, BigDecimal paidAmount, BigDecimal creditedAmount, String status) {}
    public record Line(long id, String description, BigDecimal amount, String currency) {}
    public record Payment(UUID id, UUID invoiceId, BigDecimal amount, String reference, String recordedBy, Instant paidAt, String method) {}
    public record CreditNote(UUID id, UUID invoiceId, BigDecimal amount, String reason, String recordedBy, Instant issuedAt) {}
    public record InvoiceDetail(Invoice invoice, List<Line> lines, List<Payment> payments, List<CreditNote> creditNotes) {}
    public record PaymentInput(UUID eventId, BigDecimal amount, String reference, String actorSub, String method) {}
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
        List<Payment> payments = db.sql("select id,invoice_id as invoiceId,amount,reference,recorded_by as recordedBy,paid_at as paidAt,method from payment where invoice_id=:id order by paid_at,id")
                .param("id", id).query(Payment.class).list();
        var credits = db.sql("""
                select id,invoice_id as invoiceId,amount,reason,recorded_by as recordedBy,issued_at as issuedAt
                from credit_note where invoice_id=:id order by issued_at,id
                """).param("id", id).query(CreditNote.class).list();
        return new InvoiceDetail(invoice, lines, payments, credits);
    }

    @Transactional
    public Invoice recordPayment(UUID invoiceId, PaymentInput input) {
        return settle(invoiceId, input.eventId(), input.amount(), input.reference(), input.actorSub(), input.method());
    }

    @Transactional
    public Invoice issueCredit(UUID invoiceId, UUID eventId, BigDecimal amount, String reason, String actor) {
        return settle(invoiceId, eventId, amount, reason, actor, null);
    }

    private Invoice settle(UUID invoiceId, UUID eventId, BigDecimal amount, String reference, String actor, String method) {
        Invoice invoice = db.sql(invoiceSelect() + " where id=:id for update").param("id", invoiceId)
                .query(Invoice.class).optional().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Invoice not found."));
        boolean credit = method == null;
        String insert = credit
                ? "insert into credit_note(id,invoice_id,amount,reason,recorded_by) values(:id,:invoice,:amount,:text,:actor)"
                : "insert into payment(id,invoice_id,amount,reference,recorded_by,method) values(:id,:invoice,:amount,:text,:actor,:method)";
        var query = db.sql(insert + " on conflict(id) do nothing").param("id", eventId)
                .param("invoice", invoiceId).param("amount", amount).param("text", reference.strip()).param("actor", actor);
        if (!credit) query.param("method", method);
        if (query.update() == 0) {
            String match = credit
                    ? "select count(*) from credit_note where id=:id and invoice_id=:invoice and amount=:amount and reason=:text"
                    : "select count(*) from payment where id=:id and invoice_id=:invoice and amount=:amount and reference=:text and method=:method";
            var retry = db.sql(match).param("id", eventId).param("invoice", invoiceId)
                    .param("amount", amount).param("text", reference.strip());
            if (!credit) retry.param("method", method);
            if (retry.query(Integer.class).single() != 1)
                throw new ResponseStatusException(CONFLICT, "Event ID already used.");
            return invoice;
        }
        BigDecimal paid = credit ? invoice.paidAmount() : invoice.paidAmount().add(amount);
        BigDecimal credited = credit ? invoice.creditedAmount().add(amount) : invoice.creditedAmount();
        int comparison = paid.add(credited).compareTo(invoice.totalAmount());
        if (comparison > 0) throw new ResponseStatusException(CONFLICT, "Amount exceeds the remaining balance.");
        String status = comparison == 0 ? "PAID" : "OVERDUE".equals(invoice.status()) ? "OVERDUE" : "PARTIALLY_PAID";
        return db.sql("update invoice set paid_amount=:paid,credited_amount=:credited,status=:status where id=:id returning " + invoiceColumns())
                .param("paid", paid).param("credited", credited).param("status", status).param("id", invoiceId)
                .query(Invoice.class).single();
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

    public record Usage(@jakarta.validation.constraints.Positive long clientId,
            @jakarta.validation.constraints.PositiveOrZero long storageDays,
            @jakarta.validation.constraints.PositiveOrZero long pickedLines,
            @jakarta.validation.constraints.PositiveOrZero long shipments) {}

    @Value("${stockpro.rates.storage}") private BigDecimal storageRate;
    @Value("${stockpro.rates.picking}") private BigDecimal pickingRate;
    @Value("${stockpro.rates.shipping}") private BigDecimal shippingRate;

    private record Fee(String description, BigDecimal amount) {}

    private void addFee(List<Fee> fees, String label, long units, BigDecimal rate) {
        if (units == 0) return;
        if (rate.signum() <= 0 || rate.stripTrailingZeros().scale() > 2)
            throw new IllegalStateException("Invalid billing rate.");
        fees.add(new Fee(label + " | " + units + " x " + rate.toPlainString() + " MAD",
                rate.multiply(BigDecimal.valueOf(units))));
    }

    @Transactional
    public int generateInvoices(YearMonth month, List<Usage> usage) {
        var fees = new java.util.HashMap<Long, List<Fee>>();
        for (Usage item : usage) {
            var charges = new java.util.ArrayList<Fee>();
            addFee(charges, "Storage (location-days)", item.storageDays(), storageRate);
            addFee(charges, "Picking (lines)", item.pickedLines(), pickingRate);
            addFee(charges, "Shipping (shipments)", item.shipments(), shippingRate);
            if (fees.putIfAbsent(item.clientId(), charges) != null)
                throw new ResponseStatusException(BAD_REQUEST, "Duplicate client usage.");
        }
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
        fees.forEach((client, charges) -> { if (!charges.isEmpty()) clients.add(client); });
        int generated = 0;
        for (Long clientId : clients) {
            List<Charge> lines = grouped.getOrDefault(clientId, List.of());
            List<CustomsCase> customsLines = customsByClient.getOrDefault(clientId, List.of());
            BigDecimal total = lines.stream().map(Charge::amount).reduce(BigDecimal.ZERO, BigDecimal::add)
                    .add(customsLines.stream().map(CustomsCase::totalTaxesMad).reduce(BigDecimal.ZERO, BigDecimal::add));
            var serviceFees = fees.getOrDefault(clientId, List.of());
            total = total.add(serviceFees.stream().map(Fee::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
            UUID id = UUID.randomUUID();
            int inserted = db.sql("""
                    insert into invoice(id,client_id,period_start,period_end,issued_at,due_at,currency,total_amount,status)
                    values(:id,:client,:start,:end,clock_timestamp(),:due,'MAD',:total,'ISSUED') on conflict(client_id,period_start) do nothing
                    """).param("id", id).param("client", clientId).param("start", start).param("end", end)
                    .param("due", end.plusDays(30)).param("total", total).update();
            if (inserted == 0) continue;
            for (Charge line : lines) db.sql("insert into invoice_line(invoice_id,description,amount) values(:invoice,:description,:amount)")
                    .param("invoice", id).param("description", line.description()).param("amount", line.amount()).update();
            for (Fee fee : serviceFees)
                db.sql("insert into invoice_line(invoice_id,description,amount) values(:invoice,:description,:amount)")
                    .param("invoice", id).param("description", fee.description()).param("amount", fee.amount()).update();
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
        List<CustomsCase> pending = db.sql(customsSelect() + " where status='EN_ATTENTE_DOUANE' order by updated_at limit 20")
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
            if (!withinLimit(id, client, result.getTotalTaxesMad())) {
                db.sql("""
                    update customs_case set last_error='Monthly customs credit limit exceeded',
                        updated_at=clock_timestamp() where id=:id and status='EN_ATTENTE_DOUANE'
                    """).param("id", id).update();
                return;
            }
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

    private boolean withinLimit(UUID id, long client, BigDecimal amount) {
        // Serialize quotes for the same client before checking the monthly total.
        db.sql("select pg_advisory_xact_lock(:client)").param("client", client).query((rs, row) -> true).single();
        var month = YearMonth.from(findCustomsCase(id).createdAt().atZone(java.time.ZoneOffset.UTC));
        var used = db.sql("""
                select coalesce(sum(total_taxes_mad),0) from customs_case
                where client_id=:client and status in ('CALCULEE','FACTUREE')
                  and created_at >= :start and created_at < :endTime
                """).param("client", client)
                .param("start", java.sql.Timestamp.from(month.atDay(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()))
                .param("endTime", java.sql.Timestamp.from(month.plusMonths(1).atDay(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()))
                .query(BigDecimal.class).single();
        return used.add(amount).compareTo(monthlyLimit) <= 0;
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
    public CustomsCase findCustomsCase(UUID id) {
        return db.sql(customsSelect() + " where id=:id").param("id", id).query(CustomsCase.class).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Customs case not found."));
    }
    private String invoiceSelect() { return "select " + invoiceColumns() + " from invoice"; }
    private String invoiceColumns() { return "id,client_id as clientId,period_start as periodStart,period_end as periodEnd,issued_at as issuedAt,due_at as dueAt,currency,total_amount as totalAmount,paid_amount as paidAmount,credited_amount as creditedAmount,status"; }
    private String customsSelect() { return "select id,client_id as clientId,nomenclature_code as nomenclatureCode,origin_country as originCountry,customs_value_mad as customsValueMad,duty_mad as dutyMad,vat_mad as vatMad,service_fee_mad as serviceFeeMad,total_taxes_mad as totalTaxesMad,status,attempts,last_error as lastError,created_by as createdBy,created_at as createdAt,updated_at as updatedAt from customs_case"; }
}
