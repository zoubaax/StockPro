package ma.upf.stockpro.billing;

import jakarta.validation.Valid;
import ma.upf.stockpro.billing.BillingService.Usage;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {
    private final BillingService billing;
    private final InvoicePdf pdf;
    public BillingController(BillingService billing, InvoicePdf pdf) { this.billing = billing; this.pdf = pdf; }

    public record ChargeInput(@Positive long clientId, @NotBlank @Size(max=200) String description,
                              @NotNull @DecimalMin("0.01") @Digits(integer=10, fraction=2) BigDecimal amount,
                              @NotBlank @Size(max=255) String actorSub) {}
    public record PaymentInput(@NotNull UUID eventId, @NotNull @DecimalMin("0.01") @Digits(integer=10, fraction=2) BigDecimal amount,
                               @NotBlank @Size(max=120) String reference, @NotBlank @Size(max=255) String actorSub,
                               @NotNull @Pattern(regexp="BANK_TRANSFER|DIRECT_DEBIT|SIMULATED_CARD") String method) {}
    public record CreditInput(@NotNull UUID eventId, @NotNull @DecimalMin("0.01") @Digits(integer=10, fraction=2) BigDecimal amount,
                              @NotBlank @Size(max=120) String reason, @NotBlank @Size(max=255) String actorSub) {}
    public record CustomsInput(@NotNull UUID id, @Positive long clientId, @NotBlank @Pattern(regexp="[0-9]{6,10}") String nomenclatureCode,
            @NotBlank @Pattern(regexp="[A-Za-z]{2}") String originCountry,
            @NotNull @DecimalMin("0.01") @Digits(integer=10, fraction=2) BigDecimal customsValueMad,
            @NotBlank @Size(max=255) String actorSub) {}
    public record Generated(int invoices, YearMonth period) {}
    public record BillingStatus(long clientId, int unpaidInvoices) {}

    @GetMapping("/invoices")
    List<BillingService.Invoice> invoices(@RequestParam(required=false) Long clientId,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        return billing.invoices(clientId, page, size);
    }

    @GetMapping("/invoices/{id}")
    BillingService.InvoiceDetail invoice(@PathVariable UUID id) { return billing.invoice(id); }

    @GetMapping(value="/invoices/{id}/pdf", produces=MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        byte[] bytes = pdf.render(billing.invoice(id));
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=stockpro-invoice-" + id + ".pdf")
                .body(bytes);
    }

    @GetMapping("/charges")
    List<BillingService.Charge> charges(@RequestParam(required=false) Long clientId,
                                        @RequestParam(defaultValue="false") boolean activeOnly) {
        return billing.charges(clientId, activeOnly);
    }

    @PostMapping("/charges")
    BillingService.Charge addCharge(@Valid @RequestBody ChargeInput input) {
        return billing.addCharge(input.clientId(), input.description(), input.amount(), input.actorSub());
    }

    @PatchMapping("/charges/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void active(@PathVariable long id, @RequestParam boolean active) { billing.setChargeActive(id, active); }

    public record UsageBatch(@NotNull java.util.List<@NotNull @Valid Usage> usage) {}

    @PostMapping("/invoices/generate")
    Generated generate(@RequestParam String period, @Valid @RequestBody UsageBatch batch) {
        try { YearMonth month = YearMonth.parse(period); return new Generated(billing.generateInvoices(month, batch.usage()), month); }
        catch (java.time.DateTimeException failure) { throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Use period YYYY-MM."); }
    }

    @PostMapping("/invoices/{id}/credit-notes")
    BillingService.Invoice credit(@PathVariable UUID id, @Valid @RequestBody CreditInput input) {
        return billing.issueCredit(id, input.eventId(), input.amount(), input.reason(), input.actorSub());
    }

    @PostMapping("/invoices/{id}/payments")
    BillingService.Invoice payment(@PathVariable UUID id, @Valid @RequestBody PaymentInput input) {
        return billing.recordPayment(id, new BillingService.PaymentInput(input.eventId(), input.amount(), input.reference(), input.actorSub(), input.method()));
    }

    @GetMapping("/customs-cases/{id}")
    BillingService.CustomsCase customsCase(@PathVariable UUID id) {
        return billing.findCustomsCase(id);
    }

    @GetMapping("/customs-cases")
    List<BillingService.CustomsCase> customsCases(@RequestParam(required=false) Long clientId,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        return billing.customsCases(clientId, page, size);
    }

    @PostMapping("/customs-cases")
    BillingService.CustomsCase openCustomsCase(@Valid @RequestBody CustomsInput input) {
        return billing.openCustomsCase(input.id(), input.clientId(), input.nomenclatureCode(), input.originCountry(),
                input.customsValueMad(), input.actorSub());
    }

    public record Revenue(BigDecimal amount) {}

    @GetMapping("/revenue")
    Revenue revenue(@RequestParam(required=false) Long clientId,
                    @RequestParam Instant start, @RequestParam Instant end) {
        return new Revenue(billing.revenue(clientId, start, end));
    }

    @GetMapping("/status/{clientId}")
    BillingStatus status(@PathVariable @Positive long clientId) { return new BillingStatus(clientId, billing.unpaidCount(clientId)); }
}
