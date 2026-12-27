package ma.upf.j2ee.backend.procurement;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.inject.Inject;
import jakarta.json.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.ws.rs.*;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Form;
import jakarta.ws.rs.core.Response;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.security.AccessService;
import ma.upf.j2ee.backend.security.OidcConfig;
import ma.upf.j2ee.backend.domain.TypeEmplacement;

import java.io.StringReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.concurrent.TimeUnit;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed("ACHETEUR")
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
@Path("procurement")
@Consumes("application/json")
@Produces("application/json")
public class ProcurementResource {
    @EJB
    private AccessService access;
    @Inject
    private OidcConfig oidc;
    @PersistenceContext(unitName = "stockpro")
    private EntityManager em;

    private Client client;
    private String suppliersUrl;
    private String purchaseOrdersUrl;
    private String replenishmentOffersUrl;
    private String token;
    private Instant renewAt = Instant.EPOCH;

    @PostConstruct
    void start() {
        String serviceUrl = System.getenv().getOrDefault("STOCKPRO_PROCUREMENT_URL", "http://127.0.0.1:8092")
                + "/api/v1";
        suppliersUrl = serviceUrl + "/suppliers";
        purchaseOrdersUrl = serviceUrl + "/purchase-orders";
        replenishmentOffersUrl = serviceUrl + "/replenishment/offers";
        client = ClientBuilder.newBuilder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build();
    }

    @PreDestroy
    void stop() {
        client.close();
    }

    public record ArticleChoice(Long id, String reference, String designation, String clientName) {}
    public record ReplenishmentOffer(long offerId, long supplierId, String supplierName, String sku,
                                     String designation, BigDecimal unitPrice, String currency,
                                     int minQuantity, int leadDays) {}
    public record ReplenishmentAlert(long articleId, String reference, String designation, String clientName,
                                     int available, int reorderPoint, int shortage, List<ReplenishmentOffer> offers) {}

    @GET @Path("replenishment")
    public List<ReplenishmentAlert> replenishment() {
        access.current();
        var raw = em.createQuery("""
                select a.id, a.reference, a.designation, a.client.raisonSociale, a.seuilReapprovisionnement,
                       coalesce(sum(case when s.id is not null and l.dluo is not null and l.dluo < :today then 0
                           when s.id is not null and (s.emplacement.bloque = true or
                               s.emplacement.type = :customsHold) then 0
                           else (s.quantite - s.reservee) end), 0)
                from Article a left join a.lots l left join l.stocks s
                where a.archiveLe is null and a.seuilReapprovisionnement > 0
                group by a.id, a.reference, a.designation, a.client.raisonSociale, a.seuilReapprovisionnement
                having coalesce(sum(case when s.id is not null and l.dluo is not null and l.dluo < :today then 0
                           when s.id is not null and (s.emplacement.bloque = true or
                               s.emplacement.type = :customsHold) then 0
                           else (s.quantite - s.reservee) end), 0) < a.seuilReapprovisionnement
                order by a.reference
                """, Object[].class).setParameter("today", LocalDate.now())
                .setParameter("customsHold", TypeEmplacement.SOUS_DOUANE).getResultList();
        if (raw.isEmpty()) return List.of();
        var ids = raw.stream().map(row -> (Long) row[0]).toList();
        String query = "?articleIds=" + ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        JsonArray offerArray = callReplenishment(query);
        var offers = offerArray.stream().map(JsonValue::asJsonObject).collect(Collectors.groupingBy(
                o -> o.getJsonNumber("articleId").longValueExact(), Collectors.mapping(o -> new ReplenishmentOffer(
                        o.getJsonNumber("offerId").longValueExact(), o.getJsonNumber("supplierId").longValueExact(),
                        o.getString("supplierName"), o.getString("sku"), o.getString("designation"),
                        o.getJsonNumber("unitPrice").bigDecimalValue(), o.getString("currency"),
                        o.getInt("minQuantity"), o.getInt("leadDays")), Collectors.toList())));
        return raw.stream().map(row -> {
            int available = ((Number) row[5]).intValue();
            int threshold = ((Number) row[4]).intValue();
            return new ReplenishmentAlert((Long) row[0], (String) row[1], (String) row[2], (String) row[3],
                    available, threshold, threshold - available, offers.getOrDefault((Long) row[0], List.of()));
        }).toList();
    }

    @GET @Path("articles")
    public Page<ArticleChoice> articles(@QueryParam("q") @DefaultValue("") String q, @QueryParam("page") int page) {
        access.current();
        checkSearch(q, page);
        var rows = em.createQuery("""
                select a.id, a.reference, a.designation, a.client.raisonSociale from Article a
                where a.archiveLe is null and (locate(lower(:q),lower(a.reference))>0
                    or locate(lower(:q),lower(a.designation))>0 or locate(lower(:q),lower(a.client.raisonSociale))>0)
                order by a.reference, a.id
                """, Object[].class).setParameter("q", q.strip()).setFirstResult(page * 10).setMaxResults(11)
                .getResultList();
        return new Page<>(rows.stream().limit(10)
                .map(a -> new ArticleChoice((Long) a[0], (String) a[1], (String) a[2], (String) a[3])).toList(),
                rows.size() > 10);
    }

    @GET @Path("suppliers")
    public Response suppliers(@QueryParam("q") @DefaultValue("") String q, @QueryParam("page") int page,
                              @QueryParam("active") @DefaultValue("true") boolean active) {
        return list("", q, page, active);
    }

    @GET @Path("suppliers/{supplier}/offers")
    public Response offers(@PathParam("supplier") long supplier, @QueryParam("q") @DefaultValue("") String q,
                           @QueryParam("page") int page, @QueryParam("active") @DefaultValue("true") boolean active) {
        return list("/" + supplier + "/offers", q, page, active);
    }

    private void checkSearch(String q, int page) {
        if (page < 0 || page > Integer.MAX_VALUE / 10 || q.length() > 120)
            throw new CatalogException(400, "Invalid search or page.");
    }

    private Response list(String path, String q, int page, boolean active) {
        access.current();
        checkSearch(q, page);
        return call(path + "?active=" + active + "&page=" + page + "&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8),
                "GET", null);
    }

    @POST @Path("suppliers")
    public Response createSupplier(JsonObject body) {
        return save("", "POST", body, false);
    }

    @PUT @Path("suppliers/{id}")
    public Response updateSupplier(@PathParam("id") long id, JsonObject body) {
        return save("/" + id, "PUT", body, false);
    }

    @POST @Path("suppliers/{supplier}/offers")
    public Response createOffer(@PathParam("supplier") long supplier, JsonObject body) {
        return save("/" + supplier + "/offers", "POST", body, true);
    }

    @PUT @Path("suppliers/{supplier}/offers/{id}")
    public Response updateOffer(@PathParam("supplier") long supplier, @PathParam("id") long id, JsonObject body) {
        return save("/" + supplier + "/offers/" + id, "PUT", body, true);
    }

    @GET @Path("purchase-orders")
    public Response purchaseOrders(@QueryParam("q") @DefaultValue("") String q,
                                   @QueryParam("status") @DefaultValue("") String status,
                                   @QueryParam("page") int page) {
        access.current();
        checkSearch(q, page);
        String query = "?page=" + page + "&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8)
                + "&status=" + URLEncoder.encode(status, StandardCharsets.UTF_8);
        return callPurchaseOrders(query, "GET", null);
    }

    @GET @Path("purchase-orders/activity")
    public Response purchaseOrderActivity() {
        access.current();
        return callPurchaseOrders("/activity", "GET", null);
    }

    @GET @Path("purchase-orders/{id}")
    public Response purchaseOrder(@PathParam("id") long id) {
        access.current();
        return callPurchaseOrders("/" + id, "GET", null);
    }

    @POST @Path("purchase-orders")
    public Response createPurchaseOrder(JsonObject body) {
        return savePurchaseOrder("", "POST", body);
    }

    @POST @Path("purchase-orders/{id}/deliveries")
    public Response recordDelivery(@PathParam("id") long id, JsonObject body) {
        return savePurchaseOrder("/" + id + "/deliveries", "POST", body);
    }

    private Response savePurchaseOrder(String path, String method, JsonObject body) {
        access.current();
        if (body == null) throw new CatalogException(400, "Missing input.");
        return callPurchaseOrders(path, method, body);
    }

    private Response callPurchaseOrders(String path, String method, JsonObject body) {
        try {
            var request = client.target(purchaseOrdersUrl + path).request("application/json")
                    .header("Authorization", "Bearer " + serviceToken());
            try (var response = body == null ? request.get() : request.method(method, Entity.json(body.toString()))) {
                int status = response.getStatus();
                if (status == 401) renewAt = Instant.EPOCH;
                if (status != 200 && status != 201 && status != 400 && status != 404 && status != 409)
                    throw unavailable();
                return Response.status(status).type("application/json").entity(response.readEntity(String.class)).build();
            }
        } catch (ProcessingException | JsonException ex) {
            throw unavailable();
        }
    }

    private JsonArray callReplenishment(String path) {
        try (var response = client.target(replenishmentOffersUrl + path).request("application/json")
                .header("Authorization", "Bearer " + serviceToken()).get()) {
            int status = response.getStatus();
            if (status == 401) renewAt = Instant.EPOCH;
            if (status != 200) throw unavailable();
            try (var reader = Json.createReader(new StringReader(response.readEntity(String.class)))) {
                return reader.readArray();
            }
        } catch (ProcessingException | JsonException ex) { throw unavailable(); }
    }

    private Response save(String path, String method, JsonObject body, boolean offer) {
        access.current();
        if (body == null) throw new CatalogException(400, "Missing input.");
        return call(path, method, offer ? withArticle(body) : body);
    }

    // Snapshot descriptive data from the core. The purchasing database never queries core tables.
    private JsonObject withArticle(JsonObject body) {
        var result = Json.createObjectBuilder(body).remove("articleReference").remove("clientName");
        var value = body.get("articleId");
        if (value == null || value == JsonValue.NULL) return result.build();
        if (!(value instanceof JsonNumber number) || !number.isIntegral())
            throw new CatalogException(400, "Invalid article.");
        long id;
        try {
            id = number.longValueExact();
        } catch (ArithmeticException ex) {
            throw new CatalogException(400, "Invalid article.");
        }
        var article = em.createQuery("""
                select a.reference, a.client.raisonSociale from Article a where a.id=:id and a.archiveLe is null
                """, Object[].class).setParameter("id", id).getResultList().stream().findFirst()
                .orElseThrow(() -> new CatalogException(400, "Select an active article or remove the link."));
        return result.add("articleReference", (String) article[0]).add("clientName", (String) article[1]).build();
    }

    private String serviceToken() {
        Instant now = Instant.now();
        if (now.isBefore(renewAt)) return token;
        var form = new Form().param("grant_type", "client_credentials").param("client_id", oidc.getClientId())
                .param("client_secret", oidc.getSecret());
        try (var response = client.target(oidc.getIssuer() + "/protocol/openid-connect/token")
                .request("application/json").post(Entity.form(form))) {
            if (response.getStatus() != 200) throw unavailable();
            try (var reader = Json.createReader(new StringReader(response.readEntity(String.class)))) {
                var credentials = reader.readObject();
                token = credentials.getString("access_token");
                renewAt = now.plusSeconds(credentials.getInt("expires_in", 0) - 30L);
                return token;
            }
        }
    }

    private Response call(String path, String method, JsonObject body) {
        try {
            var request = client.target(suppliersUrl + path).request("application/json")
                    .header("Authorization", "Bearer " + serviceToken());
            try (var response = body == null ? request.get() : request.method(method, Entity.json(body.toString()))) {
                int status = response.getStatus();
                if (status == 401) renewAt = Instant.EPOCH;
                if (status != 200 && status != 201 && status != 400 && status != 404 && status != 409)
                    throw unavailable();
                return Response.status(status).type("application/json").entity(response.readEntity(String.class)).build();
            }
        } catch (ProcessingException | JsonException ex) {
            throw unavailable();
        }
    }

    private CatalogException unavailable() {
        return new CatalogException(503, "Purchasing service unavailable. Try again later.");
    }
}
