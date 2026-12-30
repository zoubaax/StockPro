package ma.upf.j2ee.backend.billing;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptors;
import jakarta.json.Json;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.ws.rs.*;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Form;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.security.AccessService;
import ma.upf.j2ee.backend.security.OidcConfig;
import java.io.StringReader;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"ADMIN", "CLIENT", "COMPTABLE", "TRANSITAIRE"})
@Path("billing")
@Consumes("application/json")
@Produces("application/json")
public class BillingResource {
    @EJB private AccessService access;
    @Inject private OidcConfig oidc;
    @Inject private WarehouseUsage usage;
    @Inject private CustomsStock customsStock;

    @jakarta.ejb.Schedule(dayOfMonth="1", hour="0", minute="10", timezone="UTC", persistent=false)
    public void generatePreviousMonth() {
        var month = java.time.YearMonth.now(java.time.Clock.systemUTC()).minusMonths(1);
        try (var response = generate(month.toString())) {
            if (response.getStatus() != 200) throw unavailable();
            var result = response.readEntity(String.class);
            java.util.logging.Logger.getLogger(BillingResource.class.getName())
                    .info("Scheduled billing for " + month + ": " + result);
        }
    }
    @PersistenceContext(unitName="stockpro") private EntityManager em;
    @Context private SecurityContext security;
    private Client client;
    private String baseUrl;
    private String token;
    private Instant renewAt = Instant.EPOCH;

    public record ChargeInput(@Positive long clientId, @NotBlank @Size(max=200) String description,
            @NotNull @DecimalMin("0.01") @Digits(integer=10,fraction=2) BigDecimal amount) {}
    public record PaymentInput(@NotNull UUID eventId, @NotNull @DecimalMin("0.01") @Digits(integer=10,fraction=2) BigDecimal amount,
            @NotBlank @Size(max=120) String reference, @NotNull @Pattern(regexp="BANK_TRANSFER|DIRECT_DEBIT|SIMULATED_CARD") String method) {}
    public record CreditInput(@NotNull UUID eventId, @NotNull @DecimalMin("0.01") @Digits(integer=10,fraction=2) BigDecimal amount,
            @NotBlank @Size(max=120) String reason) {}
    public record CustomsInput(@Positive long stockId, @NotNull UUID id, @Positive long clientId, @NotBlank @Pattern(regexp="[0-9]{6,10}") String nomenclatureCode,
            @NotBlank @Pattern(regexp="[A-Za-z]{2}") String originCountry,
            @NotNull @DecimalMin("0.01") @Digits(integer=10,fraction=2) BigDecimal customsValueMad) {}
    public record ClientOption(long id, String code, String name) {}

    @PostConstruct void start() {
        baseUrl = System.getenv().getOrDefault("STOCKPRO_BILLING_URL", "http://127.0.0.1:8094") + "/api/v1/billing";
        client = ClientBuilder.newBuilder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build();
    }
    @PreDestroy void stop() { if (client != null) client.close(); }

    @RolesAllowed("ADMIN")
    @jakarta.interceptor.ExcludeClassInterceptors
    @jakarta.ejb.TransactionAttribute(jakarta.ejb.TransactionAttributeType.NOT_SUPPORTED)
    public BigDecimal reportRevenue(Long clientId, Instant start, Instant end) {
        String search = "?start=" + encode(start.toString()) + "&end=" + encode(end.toString());
        if (clientId != null) search += "&clientId=" + clientId;
        try (var response = forward("revenue" + search, "GET", null)) {
            if (response.getStatus() != 200) throw unavailable();
            try (var reader = Json.createReader(new StringReader(response.readEntity(String.class)))) {
                return reader.readObject().getJsonNumber("amount").bigDecimalValue();
            }
        }
    }

    @GET @Path("invoices")
    @RolesAllowed({"ADMIN", "CLIENT", "COMPTABLE"})
    public Response invoices(@QueryParam("clientId") Long clientId, @QueryParam("page") @DefaultValue("0") int page,
            @QueryParam("size") @DefaultValue("50") int size) {
        var caller = access.current();
        if (page < 0 || size < 1 || size > 100) throw new CatalogException(400, "Invalid invoice filter.");
        if (caller.roles().contains("CLIENT")) clientId = requiredClient(caller);
        String query = "?page=" + page + "&size=" + size;
        if (clientId != null) query += "&clientId=" + clientId;
        return forward("invoices" + query, "GET", null);
    }

    @GET @Path("clients")
    @RolesAllowed({"ADMIN", "COMPTABLE", "TRANSITAIRE"})
    public java.util.List<ClientOption> clients(@QueryParam("q") @DefaultValue("") String q) {
        if (q.length() > 120) throw new CatalogException(400, "Invalid client search.");
        return em.createQuery("select c.id,c.code,c.raisonSociale from Client c where :q='' or lower(c.code) like :term or lower(c.raisonSociale) like :term order by c.code", Object[].class)
                .setParameter("q", q.strip()).setParameter("term", "%" + q.strip().toLowerCase(java.util.Locale.ROOT) + "%")
                .setMaxResults(100).getResultList().stream().map(row -> new ClientOption((Long)row[0],(String)row[1],(String)row[2])).toList();
    }

    @GET @Path("invoices/{id}")
    @RolesAllowed({"ADMIN", "CLIENT", "COMPTABLE"})
    public Response invoice(@PathParam("id") UUID id) {
        ensureInvoiceScope(id);
        return forward("invoices/" + id, "GET", null);
    }

    @GET @Path("invoices/{id}/pdf")
    @Produces("application/pdf")
    @RolesAllowed({"ADMIN", "CLIENT", "COMPTABLE"})
    public Response invoicePdf(@PathParam("id") UUID id) {
        ensureInvoiceScope(id);
        try (var result = client.target(baseUrl + "/invoices/" + id + "/pdf").request("application/pdf")
                .header("Authorization", "Bearer " + serviceToken()).get()) {
            if (result.getStatus() == 404) throw new CatalogException(404, "Invoice not found.");
            if (result.getStatus() != 200) throw unavailable();
            return Response.ok(result.readEntity(byte[].class), "application/pdf")
                    .header("Content-Disposition", result.getHeaderString("Content-Disposition")).build();
        } catch (ProcessingException ex) { throw unavailable(); }
    }

    @GET @Path("charges")
    @RolesAllowed({"ADMIN", "COMPTABLE"})
    public Response charges(@QueryParam("clientId") Long clientId, @QueryParam("activeOnly") @DefaultValue("false") boolean activeOnly) {
        String query = "?activeOnly=" + activeOnly + (clientId == null ? "" : "&clientId=" + clientId);
        return forward("charges" + query, "GET", null);
    }

    @POST @Path("charges")
    @RolesAllowed({"ADMIN", "COMPTABLE"})
    public Response addCharge(@Valid ChargeInput input) {
        validateClient(input.clientId());
        return forward("charges", "POST", Json.createObjectBuilder().add("clientId", input.clientId())
                .add("description", input.description().strip()).add("amount", input.amount())
                .add("actorSub", security.getUserPrincipal().getName()).build());
    }

    @PATCH @Path("charges/{id}")
    @RolesAllowed({"ADMIN", "COMPTABLE"})
    public Response setCharge(@PathParam("id") @Positive long id, @QueryParam("active") boolean active) {
        return forward("charges/" + id + "?active=" + active, "PATCH", null);
    }

    @POST @Path("invoices/generate")
    @RolesAllowed({"ADMIN", "COMPTABLE"})
    public Response generate(@QueryParam("period") @NotBlank @Pattern(regexp="[0-9]{4}-[0-9]{2}") String period) {
        try {
            return forward("invoices/generate?period=" + encode(period), "POST",
                    usage.snapshot(java.time.YearMonth.parse(period)));
        } catch (java.time.DateTimeException invalid) {
            throw new CatalogException(400, "Invalid billing month.");
        }
    }

    @POST @Path("invoices/{id}/credit-notes")
    @RolesAllowed({"ADMIN", "COMPTABLE"})
    public Response credit(@PathParam("id") UUID id, @Valid CreditInput input) {
        return forward("invoices/" + id + "/credit-notes", "POST", Json.createObjectBuilder()
                .add("eventId", input.eventId().toString()).add("amount", input.amount())
                .add("reason", input.reason().strip()).add("actorSub", security.getUserPrincipal().getName()).build());
    }

    @POST @Path("invoices/{id}/payments")
    @RolesAllowed({"ADMIN", "CLIENT", "COMPTABLE"})
    public Response payment(@PathParam("id") UUID id, @Valid PaymentInput input) {
        ensureInvoiceScope(id);
        return forward("invoices/" + id + "/payments", "POST", Json.createObjectBuilder()
                .add("eventId", input.eventId().toString()).add("amount", input.amount())
                .add("method", input.method()).add("reference", input.reference().strip()).add("actorSub", security.getUserPrincipal().getName()).build());
    }

    @GET @Path("customs-cases")
    @RolesAllowed({"ADMIN", "COMPTABLE", "TRANSITAIRE"})
    public Response customsCases(@QueryParam("clientId") Long clientId, @QueryParam("page") @DefaultValue("0") int page,
            @QueryParam("size") @DefaultValue("50") int size) {
        var caller = access.current();
        if (page < 0 || size < 1 || size > 100) throw new CatalogException(400, "Invalid customs filter.");
        if (caller.roles().contains("TRANSITAIRE") && !caller.roles().contains("ADMIN") && clientId == null)
            return forward("customs-cases?page=" + page + "&size=" + size, "GET", null);
        String query = "?page=" + page + "&size=" + size + (clientId == null ? "" : "&clientId=" + clientId);
        return forward("customs-cases" + query, "GET", null);
    }

    @GET @Path("customs-stock")
    @RolesAllowed({"ADMIN", "COMPTABLE", "TRANSITAIRE"})
    public java.util.List<CustomsStock.Option> stock(@QueryParam("clientId") @Positive long client) {
        return customsStock.options(client);
    }

    @GET @Path("customs-links")
    @RolesAllowed({"ADMIN", "COMPTABLE", "TRANSITAIRE"})
    public java.util.List<CustomsStock.Link> links() { return customsStock.links(); }

    @GET @Path("customs-cases/{id}/destinations")
    @RolesAllowed({"ADMIN", "TRANSITAIRE"})
    public java.util.List<CustomsStock.Destination> destinations(@PathParam("id") UUID id) {
        return customsStock.destinations(id);
    }

    @POST @Path("customs-cases/{id}/release")
    @RolesAllowed({"ADMIN", "TRANSITAIRE"})
    public Response release(@PathParam("id") UUID id, @QueryParam("destination") @Positive long destination) {
        try (var response = forward("customs-cases/" + id, "GET", null)) {
            if (response.getStatus() != 200) throw new CatalogException(404, "Customs case not found.");
            try (var reader = Json.createReader(new StringReader(response.readEntity(String.class)))) {
                var item = reader.readObject();
                if (!java.util.Set.of("CALCULEE", "FACTUREE").contains(item.getString("status")))
                    throw new CatalogException(409, "Wait for customs clearance before releasing stock.");
                customsStock.release(id, item.getJsonNumber("clientId").longValue(), destination,
                        security.getUserPrincipal().getName());
            }
        }
        return Response.noContent().build();
    }

    @POST @Path("customs-cases")
    @RolesAllowed({"ADMIN", "COMPTABLE", "TRANSITAIRE"})
    public Response openCustomsCase(@Valid CustomsInput input) {
        validateClient(input.clientId());
        customsStock.link(input.id(), input.clientId(), input.stockId());
        var result = forward("customs-cases", "POST", Json.createObjectBuilder().add("id", input.id().toString())
                .add("clientId", input.clientId()).add("nomenclatureCode", input.nomenclatureCode())
                .add("originCountry", input.originCountry().toUpperCase()).add("customsValueMad", input.customsValueMad())
                .add("actorSub", security.getUserPrincipal().getName()).build());
        if (result.getStatus() != 200) throw new CatalogException(409, "Customs case could not be linked.");
        return result;
    }

    private long requiredClient(AccessService.Identity caller) {
        if (caller.clientId() == null) throw new CatalogException(403, "No client is linked to this account.");
        return caller.clientId();
    }
    private void validateClient(long id) {
        if (em.createQuery("select c.id from Client c where c.id=:id", Long.class).setParameter("id", id).setMaxResults(1).getResultList().isEmpty())
            throw new CatalogException(400, "Client does not exist.");
    }
    private void ensureInvoiceScope(UUID id) {
        var result = forward("invoices/" + id, "GET", null);
        try (result) {
            if (result.getStatus() == 404) throw new CatalogException(404, "Invoice not found.");
            if (result.getStatus() != 200) throw unavailable();
            try (var reader = Json.createReader(new StringReader(result.readEntity(String.class)))) {
                long invoiceClient = reader.readObject().getJsonObject("invoice").getJsonNumber("clientId").longValue();
                var caller = access.current();
                if (caller.roles().contains("CLIENT") && !Long.valueOf(invoiceClient).equals(caller.clientId()))
                    throw new CatalogException(403, "Invoice belongs to another client.");
            }
        } catch (JsonException ex) { throw unavailable(); }
    }
    private String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private Response forward(String path, String method, JsonObject body) {
        try (var response = "GET".equals(method)
                ? client.target(baseUrl + "/" + path).request("application/json").header("Authorization", "Bearer " + serviceToken()).get()
                : client.target(baseUrl + "/" + path).request("application/json").header("Authorization", "Bearer " + serviceToken())
                    .method(method, body == null ? null : Entity.json(body.toString()))) {
            int status = response.getStatus();
            if (status == 401) renewAt = Instant.EPOCH;
            if (status != 200 && status != 202 && status != 204 && status != 400 && status != 404 && status != 409)
                throw unavailable();
            if (status == 204) return Response.noContent().build();
            return Response.status(status).type("application/json").entity(response.readEntity(String.class)).build();
        } catch (ProcessingException | JsonException ex) { throw unavailable(); }
    }
    private String serviceToken() {
        Instant now = Instant.now(); if (now.isBefore(renewAt)) return token;
        var form = new Form().param("grant_type", "client_credentials").param("client_id", oidc.getClientId()).param("client_secret", oidc.getSecret());
        try (var response = client.target(oidc.getIssuer() + "/protocol/openid-connect/token").request("application/json").post(Entity.form(form))) {
            if (response.getStatus() != 200) throw unavailable();
            try (var reader = Json.createReader(new StringReader(response.readEntity(String.class)))) {
                var credentials = reader.readObject(); token = credentials.getString("access_token");
                renewAt = now.plusSeconds(Math.max(15, credentials.getInt("expires_in", 0) - 30L)); return token;
            }
        } catch (ProcessingException | JsonException ex) { throw unavailable(); }
    }
    private CatalogException unavailable() { return new CatalogException(503, "Billing service unavailable. Try again later."); }
}
